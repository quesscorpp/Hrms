package com.hrms.backend.dto;

import java.util.List;

public record NotificationFeedResponse(
        long unreadCount,
        List<NotificationDto> items
) {}