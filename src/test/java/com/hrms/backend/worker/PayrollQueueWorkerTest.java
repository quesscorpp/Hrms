package com.hrms.backend.worker;

import com.hrms.backend.service.BulkPayrollProcessor;
import com.hrms.backend.service.PayrollJobQueueService;
import com.hrms.backend.service.PayrollJobQueueService.QueueJob;
import com.hrms.backend.service.PayslipService;
import com.hrms.backend.service.SlackAlertService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.ListOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PayrollQueueWorkerTest {

    private StringRedisTemplate redisTemplate;
    private ListOperations<String, String> listOps;
    private ZSetOperations<String, String> zSetOps;
    private SlackAlertService slackAlertService;
    private BulkPayrollProcessor bulkPayrollProcessor;
    private PayslipService payslipService;
    private PayrollJobQueueService queueService;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redisTemplate = mock(StringRedisTemplate.class);
        listOps = mock(ListOperations.class);
        zSetOps = mock(ZSetOperations.class);
        when(redisTemplate.opsForList()).thenReturn(listOps);
        when(redisTemplate.opsForZSet()).thenReturn(zSetOps);

        slackAlertService = mock(SlackAlertService.class);
        bulkPayrollProcessor = mock(BulkPayrollProcessor.class);
        payslipService = mock(PayslipService.class);

        queueService = new PayrollJobQueueService(redisTemplate, slackAlertService, 3, 2000L);
    }

    @Test
    void failedJobRetriesThreeTimesWithExponentialBackoffThenMovesToDlqAndAlertsSlack() {
        assertThat(queueService.computeBackoffDelayMs(1)).isEqualTo(2000L);
        assertThat(queueService.computeBackoffDelayMs(2)).isEqualTo(4000L);
        assertThat(queueService.computeBackoffDelayMs(3)).isEqualTo(8000L);

        QueueJob attempt0 = new QueueJob("job-1", PayrollJobQueueService.PAYROLL_QUEUE, "BULK_PAYROLL", "2026-12", 0, 3, null, "2026-12-11T10:00:00Z");
        queueService.handleJobFailure(attempt0, "DB timeout");
        verify(zSetOps, times(1)).add(eq(PayrollJobQueueService.PAYROLL_QUEUE + ":retry"), contains("\"attempt\":1"), anyDouble());
        verifyNoInteractions(slackAlertService);

        QueueJob attempt1 = new QueueJob("job-1", PayrollJobQueueService.PAYROLL_QUEUE, "BULK_PAYROLL", "2026-12", 1, 3, "DB timeout", "2026-12-11T10:00:00Z");
        queueService.handleJobFailure(attempt1, "DB timeout");
        verify(zSetOps, times(1)).add(eq(PayrollJobQueueService.PAYROLL_QUEUE + ":retry"), contains("\"attempt\":2"), anyDouble());

        QueueJob attempt2 = new QueueJob("job-1", PayrollJobQueueService.PAYROLL_QUEUE, "BULK_PAYROLL", "2026-12", 2, 3, "DB timeout", "2026-12-11T10:00:00Z");
        queueService.handleJobFailure(attempt2, "DB timeout");
        verify(zSetOps, times(1)).add(eq(PayrollJobQueueService.PAYROLL_QUEUE + ":retry"), contains("\"attempt\":3"), anyDouble());

        // 4th failure (after 3 retries exhausted) -> moves to DLQ & triggers Slack alert
        QueueJob attempt3 = new QueueJob("job-1", PayrollJobQueueService.PAYROLL_QUEUE, "BULK_PAYROLL", "2026-12", 3, 3, "DB timeout", "2026-12-11T10:00:00Z");
        queueService.handleJobFailure(attempt3, "DB timeout");
        verify(listOps, times(1)).leftPush(eq(PayrollJobQueueService.PAYROLL_QUEUE + ":dlq"), contains("\"attempt\":4"));
        verify(slackAlertService, times(1)).sendDlqAlert(
                eq(PayrollJobQueueService.PAYROLL_QUEUE + ":dlq"),
                eq("job-1"),
                eq("BULK_PAYROLL"),
                eq("2026-12"),
                eq(4),
                eq("DB timeout")
        );
    }

    @Test
    void gracefulShutdownWaitsForInFlightPayrollCalculationToFinish() throws Exception {
        CountDownLatch jobStarted = new CountDownLatch(1);
        CountDownLatch allowJobFinish = new CountDownLatch(1);
        AtomicBoolean payrollCompleted = new AtomicBoolean(false);

        doAnswer(inv -> {
            jobStarted.countDown();
            allowJobFinish.await(5, TimeUnit.SECONDS);
            payrollCompleted.set(true);
            return null;
        }).when(bulkPayrollProcessor).processMonthlyPayroll("2026-12");

        PayrollQueueWorker worker = new PayrollQueueWorker(
                queueService, bulkPayrollProcessor, payslipService, true, 5000L
        );
        worker.start();

        QueueJob job = new QueueJob("job-drain-1", PayrollJobQueueService.PAYROLL_QUEUE, "BULK_PAYROLL", "2026-12", 0, 3, null, "2026-12-11T10:00:00Z");
        Thread workerThread = new Thread(() -> worker.executeJob(job));
        workerThread.start();

        assertThat(jobStarted.await(3, TimeUnit.SECONDS)).isTrue();
        assertThat(worker.getActiveJobCount()).isEqualTo(1);

        // Trigger ECS SIGTERM graceful shutdown in parallel while job is still running
        AtomicBoolean stopFinished = new AtomicBoolean(false);
        Thread shutdownThread = new Thread(() -> worker.stop(() -> stopFinished.set(true)));
        shutdownThread.start();

        Thread.sleep(150);
        assertThat(worker.isShuttingDown()).isTrue();
        // Worker must NOT finish stopping while payroll calculation is still running
        assertThat(stopFinished.get()).isFalse();
        assertThat(payrollCompleted.get()).isFalse();

        // Now allow the in-flight payroll calculation to complete
        allowJobFinish.countDown();
        shutdownThread.join(3000);
        workerThread.join(3000);

        assertThat(payrollCompleted.get()).isTrue();
        assertThat(stopFinished.get()).isTrue();
        assertThat(worker.getActiveJobCount()).isEqualTo(0);
        assertThat(worker.isRunning()).isFalse();
    }
}