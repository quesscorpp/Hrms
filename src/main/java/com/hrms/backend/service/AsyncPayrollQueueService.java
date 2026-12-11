package com.hrms.backend.service;

import com.hrms.backend.entity.PayrollJob;
import com.hrms.backend.repository.PayrollJobRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class AsyncPayrollQueueService {

    private static final Logger log = LoggerFactory.getLogger(AsyncPayrollQueueService.class);
    public static final String REDIS_PAYROLL_QUEUE = "hrms:queue:payroll";
    public static final String REDIS_PAYROLL_DLQ   = "hrms:dlq:payroll";

    private final PayrollJobRepository payrollJobRepository;
    private final PayrollProcessingService payrollProcessingService;
    private final PayrollBatchService payrollBatchService;
    private final StringRedisTemplate redisTemplate;
    private final ThreadPoolTaskExecutor payrollWorkerExecutor;

    public AsyncPayrollQueueService(
            PayrollJobRepository payrollJobRepository,
            PayrollProcessingService payrollProcessingService,
            PayrollBatchService payrollBatchService,
            StringRedisTemplate redisTemplate,
            @Qualifier("payrollWorkerExecutor") ThreadPoolTaskExecutor payrollWorkerExecutor) {
        this.payrollJobRepository = payrollJobRepository;
        this.payrollProcessingService = payrollProcessingService;
        this.payrollBatchService = payrollBatchService;
        this.redisTemplate = redisTemplate;
        this.payrollWorkerExecutor = payrollWorkerExecutor;
    }

    public PayrollJob enqueuePayrollJob(String monthStr, Long organizationId, String triggeredBy) {
        if (monthStr == null || monthStr.isBlank()) {
            throw new IllegalArgumentException("payrollMonth is required (expected YYYY-MM)");
        }
        String normalizedMonth = monthStr.trim();
        try {
            YearMonth.parse(normalizedMonth);
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("Invalid payroll month. Expected YYYY-MM.");
        }

        payrollBatchService.assertMonthNotLocked(normalizedMonth);

        PayrollJob job = new PayrollJob();
        job.setJobId(UUID.randomUUID().toString());
        job.setPayrollMonth(normalizedMonth);
        job.setOrganizationId(organizationId);
        job.setStatus("QUEUED");
        job.setTriggeredBy((triggeredBy == null || triggeredBy.isBlank()) ? "SYSTEM" : triggeredBy.trim());
        job.setQueuedAt(LocalDateTime.now());
        PayrollJob saved = payrollJobRepository.saveAndFlush(job);

        pushToRedisQuietly(REDIS_PAYROLL_QUEUE, saved.getJobId());
        payrollWorkerExecutor.execute(() -> executeJob(saved.getJobId()));

        return saved;
    }

    public void executeJob(String jobId) {
        PayrollJob job = payrollJobRepository.findByJobId(jobId).orElse(null);
        if (job == null) {
            log.warn("Async payroll job {} not found in database", jobId);
            return;
        }

        job.setStatus("PROCESSING");
        job.setAttemptCount((job.getAttemptCount() != null ? job.getAttemptCount() : 0) + 1);
        job.setStartedAt(LocalDateTime.now());
        job.setErrorMessage(null);
        payrollJobRepository.saveAndFlush(job);

        try {
            Map<String, Object> summary = payrollProcessingService.processMonthlyPayrollWithSummary(job.getPayrollMonth());

            int processed = summary.get("totalEmployeesProcessed") instanceof Number n ? n.intValue() : 0;
            int failed = summary.get("errors") instanceof List<?> errList ? errList.size() : 0;

            job.setStatus("COMPLETED");
            job.setBatchId(summary.get("batchId") instanceof Number n ? n.longValue() : null);
            job.setBatchVersion(summary.get("batchVersion") instanceof Number n ? n.intValue() : null);
            job.setProcessedEmployees(processed);
            job.setFailedEmployees(failed);
            job.setTotalEmployees(processed + failed);
            job.setCompletedAt(LocalDateTime.now());
            payrollJobRepository.saveAndFlush(job);

            removeFromRedisQuietly(REDIS_PAYROLL_QUEUE, jobId);
            log.info("Async payroll job {} completed for {} (batchId={}, processed={}, failed={})",
                    jobId, job.getPayrollMonth(), job.getBatchId(), processed, failed);
        } catch (Exception ex) {
            int attempts = job.getAttemptCount() != null ? job.getAttemptCount() : 1;
            int max = job.getMaxAttempts() != null ? job.getMaxAttempts() : 3;
            boolean exhausted = attempts >= max;

            job.setStatus(exhausted ? "DLQ" : "FAILED");
            job.setErrorMessage(ex.getMessage());
            job.setCompletedAt(LocalDateTime.now());
            payrollJobRepository.saveAndFlush(job);

            if (exhausted) {
                pushToRedisQuietly(REDIS_PAYROLL_DLQ, jobId);
            }
            log.error("Async payroll job {} failed on attempt {}/{} for {}: {}",
                    jobId, attempts, max, job.getPayrollMonth(), ex.getMessage(), ex);
        }
    }

    public Optional<PayrollJob> getJob(String jobId) {
        return payrollJobRepository.findByJobId(jobId);
    }

    public List<PayrollJob> getRecentJobs(String month) {
        if (month != null && !month.isBlank()) {
            return payrollJobRepository.findByPayrollMonthOrderByQueuedAtDesc(month.trim());
        }
        return payrollJobRepository.findTop20ByOrderByQueuedAtDesc();
    }

    private void pushToRedisQuietly(String key, String value) {
        try {
            redisTemplate.opsForList().rightPush(key, value);
        } catch (Exception ex) {
            log.debug("Redis unavailable while pushing {} to {} (continuing with in-JVM worker): {}",
                    value, key, ex.getMessage());
        }
    }

    private void removeFromRedisQuietly(String key, String value) {
        try {
            redisTemplate.opsForList().remove(key, 1, value);
        } catch (Exception ignored) {
            // Safe fallback when Redis is not running locally
        }
    }
}