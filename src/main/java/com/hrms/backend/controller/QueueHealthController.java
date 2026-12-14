package com.hrms.backend.controller;

import com.hrms.backend.service.PayrollJobQueueService;
import com.hrms.backend.worker.PayrollQueueWorker;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/queues")
@PreAuthorize("hasAnyRole('HR_ADMIN', 'FINANCE_ADMIN', 'SUPER_ADMIN')")
public class QueueHealthController {

    private final PayrollJobQueueService queueService;
    private final PayrollQueueWorker worker;

    public QueueHealthController(PayrollJobQueueService queueService, PayrollQueueWorker worker) {
        this.queueService = queueService;
        this.worker = worker;
    }

    @GetMapping("/health")
    public ResponseEntity<?> getQueueHealth() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("workerRunning", worker.isRunning());
        body.put("shuttingDown", worker.isShuttingDown());
        body.put("activeJobs", worker.getActiveJobCount());
        body.put("queues", List.of(
                queueService.getQueueStats(PayrollJobQueueService.PAYROLL_QUEUE),
                queueService.getQueueStats(PayrollJobQueueService.PAYSLIP_QUEUE)
        ));
        return ResponseEntity.ok(body);
    }

    @GetMapping("/{queue}/dlq")
    public ResponseEntity<List<PayrollJobQueueService.QueueJob>> inspectDlq(
            @PathVariable String queue,
            @RequestParam(defaultValue = "20") int limit
    ) {
        String queueName = resolveQueueName(queue);
        return ResponseEntity.ok(queueService.getDlqJobs(queueName, limit));
    }

    @PostMapping("/{queue}/dlq/requeue")
    public ResponseEntity<?> requeueDlq(@PathVariable String queue) {
        String queueName = resolveQueueName(queue);
        int requeued = queueService.requeueAllDlq(queueName);
        return ResponseEntity.ok(Map.of("queue", queueName, "requeuedCount", requeued));
    }
    
    private String resolveQueueName(String queue) {
        if ("payroll".equalsIgnoreCase(queue)) {
            return PayrollJobQueueService.PAYROLL_QUEUE;
        }
        if ("payslip".equalsIgnoreCase(queue)) {
            return PayrollJobQueueService.PAYSLIP_QUEUE;
        }
        throw new IllegalArgumentException("Unknown queue: " + queue + ". Expected 'payroll' or 'payslip'.");
    }
}