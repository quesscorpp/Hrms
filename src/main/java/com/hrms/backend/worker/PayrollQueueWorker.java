package com.hrms.backend.worker;

import com.hrms.backend.service.BulkPayrollProcessor;
import com.hrms.backend.service.PayrollJobQueueService;
import com.hrms.backend.service.PayrollJobQueueService.QueueJob;
import com.hrms.backend.service.PayslipService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.SmartLifecycle;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

@Component
public class PayrollQueueWorker implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(PayrollQueueWorker.class);

    private final PayrollJobQueueService queueService;
    private final BulkPayrollProcessor bulkPayrollProcessor;
    private final PayslipService payslipService;
    private final boolean workerEnabled;
    private final long shutdownDrainTimeoutMs;

    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean shuttingDown = new AtomicBoolean(false);
    private final AtomicInteger activeJobs = new AtomicInteger(0);
    private final AtomicLong nextRedisRetryAtMs = new AtomicLong(0);

    public PayrollQueueWorker(
            PayrollJobQueueService queueService,
            BulkPayrollProcessor bulkPayrollProcessor,
            PayslipService payslipService,
            @Value("${app.queue.worker.enabled:true}") boolean workerEnabled,
            @Value("${app.queue.shutdown-drain-timeout-ms:25000}") long shutdownDrainTimeoutMs
    ) {
        this.queueService = queueService;
        this.bulkPayrollProcessor = bulkPayrollProcessor;
        this.payslipService = payslipService;
        this.workerEnabled = workerEnabled;
        this.shutdownDrainTimeoutMs = shutdownDrainTimeoutMs;
    }

    @Scheduled(fixedDelayString = "${app.queue.poll-interval-ms:1000}")
    public void pollQueues() {
        if (!workerEnabled || !running.get() || shuttingDown.get()) {
            return;
        }
        if (System.currentTimeMillis() < nextRedisRetryAtMs.get()) {
            return;
        }

        try {
            drainQueue(PayrollJobQueueService.PAYROLL_QUEUE);
            drainQueue(PayrollJobQueueService.PAYSLIP_QUEUE);
        } catch (RedisConnectionFailureException ex) {
            nextRedisRetryAtMs.set(System.currentTimeMillis() + 30_000L);
            log.warn("Redis unavailable for queue polling ({}); backing off for 30s", ex.getMessage());
        }
    }

    public void drainQueue(String queueName) {
        while (running.get() && !shuttingDown.get()) {
            var nextJobOpt = queueService.pollNextJob(queueName);
            if (nextJobOpt.isEmpty()) {
                break;
            }
            executeJob(nextJobOpt.get());
        }
    }

    public void executeJob(QueueJob job) {
        if (shuttingDown.get()) {
            log.warn("Worker is shutting down; re-queueing unstarted jobId={}", job.jobId());
            queueService.enqueue(job.queueName(), job.jobType(), job.targetId());
            return;
        }

        activeJobs.incrementAndGet();
        try {
            log.info("Processing queue job jobId={} type={} targetId={} attempt={}",
                    job.jobId(), job.jobType(), job.targetId(), job.attempt() + 1);

            if ("BULK_PAYROLL".equals(job.jobType())) {
                bulkPayrollProcessor.processMonthlyPayroll(job.targetId());
            } else if ("PAYSLIP_GENERATION".equals(job.jobType())) {
                Long payrollId = Long.parseLong(job.targetId());
                payslipService.generatePayslipPdf(payrollId, null);
            } else {
                throw new IllegalArgumentException("Unsupported jobType: " + job.jobType());
            }

            log.info("Completed queue job jobId={} type={} targetId={}",
                    job.jobId(), job.jobType(), job.targetId());
        } catch (Exception ex) {
            log.error("Queue job failed jobId={} type={} attempt={}: {}",
                    job.jobId(), job.jobType(), job.attempt() + 1, ex.getMessage());
            queueService.handleJobFailure(job, ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName());
        } finally {
            activeJobs.decrementAndGet();
        }
    }

    public int getActiveJobCount() {
        return activeJobs.get();
    }

    public boolean isShuttingDown() {
        return shuttingDown.get();
    }

    @Override
    public void start() {
        shuttingDown.set(false);
        running.set(true);
        log.info("PayrollQueueWorker started (enabled={})", workerEnabled);
    }

    @Override
    public void stop() {
        shuttingDown.set(true);
        log.info("PayrollQueueWorker stopping; waiting for {} in-flight job(s) to finish...", activeJobs.get());

        long deadline = System.currentTimeMillis() + shutdownDrainTimeoutMs;
        while (activeJobs.get() > 0 && System.currentTimeMillis() < deadline) {
            try {
                Thread.sleep(100);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                break;
            }
        }

        if (activeJobs.get() > 0) {
            log.warn("PayrollQueueWorker drain timeout reached with {} active job(s) remaining", activeJobs.get());
        } else {
            log.info("PayrollQueueWorker drained all in-flight jobs cleanly.");
        }
        running.set(false);
    }

    @Override
    public void stop(Runnable callback) {
        stop();
        callback.run();
    }

    @Override
    public boolean isRunning() {
        return running.get();
    }

    @Override
    public int getPhase() {
        return Integer.MAX_VALUE - 100;
    }
}