package com.hrms.backend.dto;

import com.hrms.backend.entity.Notification;
import java.time.Instant;

public record NotificationDto(
        Long id,
        String title,
        String message,
        String type,
        String referenceId,
        boolean read,
        Instant createdAt
) {
    public static NotificationDto from(Notification notification) {
        return new NotificationDto(
                notification.getId(),
                notification.getTitle(),
                notification.getMessage(),
                notification.getType(),
                notification.getReferenceId(),
                notification.isRead(),
                notification.getCreatedAt()
        );
    }
}