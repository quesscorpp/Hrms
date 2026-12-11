package com.hrms.backend.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.time.Instant;
import java.util.Map;

@Service
public class SlackAlertService {

    private static final Logger log = LoggerFactory.getLogger(SlackAlertService.class);

    private final String webhookUrl;
    private final RestTemplate restTemplate;

    public SlackAlertService(@Value("${app.slack.webhook-url:}") String webhookUrl) {
        this.webhookUrl = webhookUrl;
        this.restTemplate = new RestTemplate();
    }

    public boolean sendDlqAlert(String queueName, String jobId, String jobType, String payload, int attempts, String lastError) {
        String message = String.format(
                ":rotating_light: *HRMS Queue DLQ Alert* | Queue: `%s` | Job ID: `%s` | Type: `%s` | Attempts: `%d` | Time: `%s`\n*Last Error:* %s\n*Payload:* `%s`",
                queueName, jobId, jobType, attempts, Instant.now(), lastError, payload
        );

        log.error("QUEUE_DLQ_ALERT queue={} jobId={} jobType={} attempts={} error={}",
                queueName, jobId, jobType, attempts, lastError);

        if (webhookUrl == null || webhookUrl.isBlank()) {
            log.info("SLACK_WEBHOOK_URL is not configured; DLQ alert logged locally for jobId={}", jobId);
            return false;
        }

        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            @SuppressWarnings("rawtypes")
            HttpEntity request = new HttpEntity(Map.of("text", message), headers);
            restTemplate.postForEntity(webhookUrl, request, String.class);
            return true;
        } catch (Exception ex) {
            log.error("Failed to dispatch Slack DLQ alert for jobId={}: {}", jobId, ex.getMessage());
            return false;
        }
    }
}