package com.hrms.backend.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;

@Service
public class PayrollJobQueueService {

    private static final Logger log = LoggerFactory.getLogger(PayrollJobQueueService.class);

    public static final String PAYROLL_QUEUE = "hrms:queue:payroll";
    public static final String PAYSLIP_QUEUE = "hrms:queue:payslip";

    public record QueueJob(
            String jobId,
            String queueName,
            String jobType,
            String targetId,
            int attempt,
            int maxRetries,
            String lastError,
            String createdAt
    ) {}

    private final StringRedisTemplate redisTemplate;
    private final SlackAlertService slackAlertService;
    private final ObjectMapper objectMapper;
    private final int maxRetries;
    private final long baseBackoffMs;

    public PayrollJobQueueService(
            StringRedisTemplate redisTemplate,
            SlackAlertService slackAlertService,
            @Value("${app.queue.max-retries:3}") int maxRetries,
            @Value("${app.queue.base-backoff-ms:2000}") long baseBackoffMs
    ) {
        this.redisTemplate = redisTemplate;
        this.slackAlertService = slackAlertService;
        this.objectMapper = new ObjectMapper();
        this.maxRetries = maxRetries;
        this.baseBackoffMs = baseBackoffMs;
    }

    public QueueJob enqueuePayrollJob(String payrollMonth) {
        return enqueue(PAYROLL_QUEUE, "BULK_PAYROLL", payrollMonth);
    }

    public QueueJob enqueuePayslipJob(Long payrollId) {
        return enqueue(PAYSLIP_QUEUE, "PAYSLIP_GENERATION", String.valueOf(payrollId));
    }

    public QueueJob enqueue(String queueName, String jobType, String targetId) {
        QueueJob job = new QueueJob(
                UUID.randomUUID().toString(),
                queueName,
                jobType,
                targetId,
                0,
                maxRetries,
                null,
                Instant.now().toString()
        );
        redisTemplate.opsForList().leftPush(queueName, serialize(job));
        log.info("Enqueued job jobId={} queue={} type={} targetId={}", job.jobId(), queueName, jobType, targetId);
        return job;
    }

    public Optional<QueueJob> pollNextJob(String queueName) {
        promoteDueRetries(queueName);
        String raw = redisTemplate.opsForList().rightPop(queueName);
        if (raw == null) {
            return Optional.empty();
        }
        return Optional.of(deserialize(raw));
    }

    /**
     * Exponential backoff: baseBackoffMs * 2^(nextAttempt - 1)
     * Attempt 1 -> 2,000ms, Attempt 2 -> 4,000ms, Attempt 3 -> 8,000ms.
     * After maxRetries (3) failures, moves job to DLQ and sends a Slack alert.
     */
    public long computeBackoffDelayMs(int nextAttempt) {
        int exponent = Math.max(0, nextAttempt - 1);
        return baseBackoffMs * (1L << exponent);
    }

    public void handleJobFailure(QueueJob job, String errorMessage) {
        int nextAttempt = job.attempt() + 1;
        QueueJob updated = new QueueJob(
                job.jobId(),
                job.queueName(),
                job.jobType(),
                job.targetId(),
                nextAttempt,
                job.maxRetries(),
                errorMessage,
                job.createdAt()
        );

        if (nextAttempt <= job.maxRetries()) {
            long delayMs = computeBackoffDelayMs(nextAttempt);
            long executeAtEpochMs = System.currentTimeMillis() + delayMs;
            redisTemplate.opsForZSet().add(retryKey(job.queueName()), serialize(updated), executeAtEpochMs);
            log.warn("Scheduled retry {}/{} for jobId={} queue={} in {}ms (error={})",
                    nextAttempt, job.maxRetries(), job.jobId(), job.queueName(), delayMs, errorMessage);
        } else {
            String serialized = serialize(updated);
            redisTemplate.opsForList().leftPush(dlqKey(job.queueName()), serialized);
            log.error("Job moved to DLQ after {} attempts: jobId={} queue={} error={}",
                    nextAttempt, job.jobId(), job.queueName(), errorMessage);
            slackAlertService.sendDlqAlert(
                    dlqKey(job.queueName()),
                    job.jobId(),
                    job.jobType(),
                    job.targetId(),
                    nextAttempt,
                    errorMessage
            );
        }
    }

    public int promoteDueRetries(String queueName) {
        String rKey = retryKey(queueName);
        long now = System.currentTimeMillis();
        Set<String> dueJobs = redisTemplate.opsForZSet().rangeByScore(rKey, 0, now);
        if (dueJobs == null || dueJobs.isEmpty()) {
            return 0;
        }
        int promoted = 0;
        for (String raw : dueJobs) {
            Long removed = redisTemplate.opsForZSet().remove(rKey, raw);
            if (removed != null && removed > 0) {
                redisTemplate.opsForList().leftPush(queueName, raw);
                promoted++;
            }
        }
        return promoted;
    }

    public Map<String, Object> getQueueStats(String queueName) {
        Long pending = redisTemplate.opsForList().size(queueName);
        Long retrying = redisTemplate.opsForZSet().size(retryKey(queueName));
        Long dlq = redisTemplate.opsForList().size(dlqKey(queueName));

        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("queue", queueName);
        stats.put("pending", pending != null ? pending : 0L);
        stats.put("retrying", retrying != null ? retrying : 0L);
        stats.put("dlq", dlq != null ? dlq : 0L);
        stats.put("maxRetries", maxRetries);
        stats.put("baseBackoffMs", baseBackoffMs);
        return stats;
    }

    public List<QueueJob> getDlqJobs(String queueName, int limit) {
        List<String> items = redisTemplate.opsForList().range(dlqKey(queueName), 0, Math.max(0, limit - 1));
        if (items == null) {
            return List.of();
        }
        return items.stream().map(this::deserialize).toList();
    }

    public int requeueAllDlq(String queueName) {
        String dKey = dlqKey(queueName);
        int count = 0;
        String raw;
        while ((raw = redisTemplate.opsForList().rightPop(dKey)) != null) {
            QueueJob old = deserialize(raw);
            QueueJob reset = new QueueJob(
                    old.jobId(),
                    old.queueName(),
                    old.jobType(),
                    old.targetId(),
                    0,
                    maxRetries,
                    null,
                    Instant.now().toString()
            );
            redisTemplate.opsForList().leftPush(queueName, serialize(reset));
            count++;
        }
        return count;
    }

    public static String retryKey(String queueName) {
        return queueName + ":retry";
    }

    public static String dlqKey(String queueName) {
        return queueName + ":dlq";
    }

    private String serialize(QueueJob job) {
        try {
            return objectMapper.writeValueAsString(job);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize queue job", e);
        }
    }

    private QueueJob deserialize(String raw) {
        try {
            return objectMapper.readValue(raw, QueueJob.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to deserialize queue job: " + raw, e);
        }
    }
}