package com.hrms.backend.worker;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hrms.backend.service.PayrollJobQueueService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
public class QueueMetricsEmfPublisher {

    private static final Logger log = LoggerFactory.getLogger(QueueMetricsEmfPublisher.class);
    static final String LOCK_KEY = "hrms:lock:queue-metrics-emf";
    static final Duration LOCK_TTL = Duration.ofSeconds(55);

    private final PayrollJobQueueService queueService;
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final boolean workerEnabled;
    private final boolean metricsEnabled;
    private final String namespace;
    private final String instanceId = UUID.randomUUID().toString();

    public QueueMetricsEmfPublisher(
            PayrollJobQueueService queueService,
            StringRedisTemplate redisTemplate,
            @Value("${app.queue.worker.enabled:true}") boolean workerEnabled,
            @Value("${app.queue.metrics.emf.enabled:true}") boolean metricsEnabled,
            @Value("${app.queue.metrics.emf.namespace:HRMS/WorkerQueues}") String namespace
    ) {
        this.queueService = queueService;
        this.redisTemplate = redisTemplate;
        this.workerEnabled = workerEnabled;
        this.metricsEnabled = metricsEnabled;
        this.namespace = namespace;
    }

    @Scheduled(fixedRateString = "${app.queue.metrics.emf.interval-ms:60000}", initialDelay = 15000)
    public void publishQueueMetrics() {
        if (!workerEnabled || !metricsEnabled) {
            return;
        }

        try {
            Boolean acquired = redisTemplate.opsForValue().setIfAbsent(LOCK_KEY, instanceId, LOCK_TTL);
            if (!Boolean.TRUE.equals(acquired)) {
                return;
            }

            emitForQueue("payroll", PayrollJobQueueService.PAYROLL_QUEUE);
            emitForQueue("payslip", PayrollJobQueueService.PAYSLIP_QUEUE);
        } catch (RedisConnectionFailureException ex) {
            log.debug("Skipping EMF queue metrics publish (Redis unavailable): {}", ex.getMessage());
        } catch (Exception ex) {
            log.warn("Failed to publish EMF queue metrics: {}", ex.getMessage());
        }
    }

    void emitForQueue(String dimensionValue, String redisQueueName) throws Exception {
        Map<String, Object> stats = queueService.getQueueStats(redisQueueName);
        long pending = ((Number) stats.getOrDefault("pending", 0L)).longValue();
        long retrying = ((Number) stats.getOrDefault("retrying", 0L)).longValue();
        long dlq = ((Number) stats.getOrDefault("dlq", 0L)).longValue();

        String emfJson = buildEmfJson(dimensionValue, pending, retrying, dlq, System.currentTimeMillis());
        writeEmfLine(emfJson);
    }

    void writeEmfLine(String emfJson) {
        System.out.println(emfJson);
    }

    String buildEmfJson(String queueName, long pending, long retrying, long dlq, long timestampMs) throws Exception {
        Map<String, Object> metricDirective = new LinkedHashMap<>();
        metricDirective.put("Namespace", namespace);
        metricDirective.put("Dimensions", List.of(List.of("QueueName")));
        metricDirective.put("Metrics", List.of(
                Map.of("Name", "QueuePending", "Unit", "Count"),
                Map.of("Name", "QueueRetrying", "Unit", "Count"),
                Map.of("Name", "QueueDlq", "Unit", "Count")
        ));

        Map<String, Object> awsBlock = new LinkedHashMap<>();
        awsBlock.put("Timestamp", timestampMs);
        awsBlock.put("CloudWatchMetrics", List.of(metricDirective));

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("_aws", awsBlock);
        payload.put("QueueName", queueName);
        payload.put("QueuePending", pending);
        payload.put("QueueRetrying", retrying);
        payload.put("QueueDlq", dlq);

        return objectMapper.writeValueAsString(payload);
    }
}