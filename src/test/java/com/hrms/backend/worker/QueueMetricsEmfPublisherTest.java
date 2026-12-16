package com.hrms.backend.worker;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hrms.backend.service.PayrollJobQueueService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class QueueMetricsEmfPublisherTest {

    @Mock
    private PayrollJobQueueService queueService;

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOps;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void buildEmfJsonProducesValidSingleLineCloudWatchPayload() throws Exception {
        QueueMetricsEmfPublisher publisher = new QueueMetricsEmfPublisher(
                queueService, redisTemplate, true, true, "HRMS/WorkerQueues"
        );

        String json = publisher.buildEmfJson("payroll", 4L, 2L, 1L, 1765864500000L);

        assertFalse(json.contains("\n"));
        JsonNode root = objectMapper.readTree(json);
        assertEquals("payroll", root.get("QueueName").asText());
        assertEquals(4L, root.get("QueuePending").asLong());
        assertEquals(2L, root.get("QueueRetrying").asLong());
        assertEquals(1L, root.get("QueueDlq").asLong());

        JsonNode directive = root.path("_aws").path("CloudWatchMetrics").get(0);
        assertEquals("HRMS/WorkerQueues", directive.get("Namespace").asText());
        assertEquals("QueueName", directive.path("Dimensions").get(0).get(0).asText());
        assertEquals(3, directive.path("Metrics").size());
    }

    @Test
    void publishEmitsPayrollAndPayslipWhenLockAcquired() {
        List<String> emitted = new ArrayList<>();
        QueueMetricsEmfPublisher publisher = new QueueMetricsEmfPublisher(
                queueService, redisTemplate, true, true, "HRMS/WorkerQueues"
        ) {
            @Override
            void writeEmfLine(String emfJson) {
                emitted.add(emfJson);
            }
        };

        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(valueOps.setIfAbsent(eq(QueueMetricsEmfPublisher.LOCK_KEY), anyString(), any(Duration.class)))
                .thenReturn(true);
        when(queueService.getQueueStats(PayrollJobQueueService.PAYROLL_QUEUE))
                .thenReturn(Map.of("pending", 3L, "retrying", 1L, "dlq", 0L));
        when(queueService.getQueueStats(PayrollJobQueueService.PAYSLIP_QUEUE))
                .thenReturn(Map.of("pending", 5L, "retrying", 0L, "dlq", 2L));

        publisher.publishQueueMetrics();

        assertEquals(2, emitted.size());
        assertTrue(emitted.get(0).contains("\"QueueName\":\"payroll\""));
        assertTrue(emitted.get(1).contains("\"QueueName\":\"payslip\""));
    }

    @Test
    void publishSkipsWhenAnotherWorkerHoldsRedisLock() {
        QueueMetricsEmfPublisher publisher = new QueueMetricsEmfPublisher(
                queueService, redisTemplate, true, true, "HRMS/WorkerQueues"
        );

        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(valueOps.setIfAbsent(eq(QueueMetricsEmfPublisher.LOCK_KEY), anyString(), any(Duration.class)))
                .thenReturn(false);

        publisher.publishQueueMetrics();

        verifyNoInteractions(queueService);
    }

    @Test
    void publishSkipsWhenWorkerDisabled() {
        QueueMetricsEmfPublisher publisher = new QueueMetricsEmfPublisher(
                queueService, redisTemplate, false, true, "HRMS/WorkerQueues"
        );

        publisher.publishQueueMetrics();

        verifyNoInteractions(redisTemplate, queueService);
    }
}