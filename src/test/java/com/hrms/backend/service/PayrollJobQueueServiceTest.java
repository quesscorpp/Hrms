package com.hrms.backend.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.ListOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PayrollJobQueueServiceTest {

    @Mock private StringRedisTemplate redisTemplate;
    @Mock private SlackAlertService slackAlertService;
    @Mock private ListOperations<String, String> listOps;
    @Mock private ZSetOperations<String, String> zSetOps;

    private PayrollJobQueueService service;

    @BeforeEach
    void setUp() {
        lenient().when(redisTemplate.opsForList()).thenReturn(listOps);
        lenient().when(redisTemplate.opsForZSet()).thenReturn(zSetOps);
        service = new PayrollJobQueueService(redisTemplate, slackAlertService, 2, 1000L);
    }

    @Test
    void enqueueAndPoll_andBackoffCalculation() {
        PayrollJobQueueService.QueueJob pJob = service.enqueuePayrollJob("2026-12");
        assertEquals(PayrollJobQueueService.PAYROLL_QUEUE, pJob.queueName());
        assertEquals(1000L, service.computeBackoffDelayMs(1));
        assertEquals(2000L, service.computeBackoffDelayMs(2));

        when(zSetOps.rangeByScore(anyString(), eq(0.0), anyDouble())).thenReturn(Set.of());
        when(listOps.rightPop(PayrollJobQueueService.PAYROLL_QUEUE)).thenReturn(null);
        assertTrue(service.pollNextJob(PayrollJobQueueService.PAYROLL_QUEUE).isEmpty());

        PayrollJobQueueService.QueueJob sJob = service.enqueuePayslipJob(55L);
        assertEquals("55", sJob.targetId());
        verify(listOps, times(2)).leftPush(anyString(), anyString());
    }

    @Test
    void handleFailure_retriesAndMovesToDlqWithAlert() {
        PayrollJobQueueService.QueueJob job = new PayrollJobQueueService.QueueJob(
                "j-1", PayrollJobQueueService.PAYROLL_QUEUE, "BULK_PAYROLL", "2026-12",
                0, 2, null, "2026-12-15T00:00:00Z");

        service.handleJobFailure(job, "DB timeout");
        verify(zSetOps).add(eq(PayrollJobQueueService.PAYROLL_QUEUE + ":retry"), anyString(), anyDouble());

        PayrollJobQueueService.QueueJob finalAttemptJob = new PayrollJobQueueService.QueueJob(
                "j-1", PayrollJobQueueService.PAYROLL_QUEUE, "BULK_PAYROLL", "2026-12",
                2, 2, "DB timeout", "2026-12-15T00:00:00Z");

        service.handleJobFailure(finalAttemptJob, "Still failing");
        verify(listOps).leftPush(eq(PayrollJobQueueService.PAYROLL_QUEUE + ":dlq"), anyString());
        verify(slackAlertService).sendDlqAlert(anyString(), eq("j-1"), eq("BULK_PAYROLL"), eq("2026-12"), eq(3), eq("Still failing"));
    }

    @Test
    void promoteRetries_stats_dlqInspectAndRequeue() {
        String serializedJob = "{\"jobId\":\"j-2\",\"queueName\":\"hrms:queue:payroll\",\"jobType\":\"BULK_PAYROLL\",\"targetId\":\"2026-12\",\"attempt\":1,\"maxRetries\":2,\"lastError\":\"err\",\"createdAt\":\"2026-12-15T00:00:00Z\"}";
        when(zSetOps.rangeByScore(anyString(), eq(0.0), anyDouble())).thenReturn(Set.of(serializedJob));
        when(zSetOps.remove(anyString(), eq(serializedJob))).thenReturn(1L);

        assertEquals(1, service.promoteDueRetries(PayrollJobQueueService.PAYROLL_QUEUE));

        when(listOps.size(anyString())).thenReturn(2L);
        when(zSetOps.size(anyString())).thenReturn(1L);
        Map<String, Object> stats = service.getQueueStats(PayrollJobQueueService.PAYROLL_QUEUE);
        assertEquals(2L, stats.get("pending"));
        assertEquals(1L, stats.get("retrying"));

        when(listOps.range(anyString(), eq(0L), eq(4L))).thenReturn(List.of(serializedJob));
        assertEquals(1, service.getDlqJobs(PayrollJobQueueService.PAYROLL_QUEUE, 5).size());

        when(listOps.rightPop(PayrollJobQueueService.PAYROLL_QUEUE + ":dlq"))
                .thenReturn(serializedJob)
                .thenReturn(null);
        assertEquals(1, service.requeueAllDlq(PayrollJobQueueService.PAYROLL_QUEUE));
    }
}