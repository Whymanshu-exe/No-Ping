package com.notification.dto;

import com.notification.enums.NotificationStatus;
import com.notification.model.NotificationChannel;

import java.time.LocalDateTime;
import java.util.UUID;

public record NotificationResponse(
        UUID id,
        String recipient,
        NotificationChannel channel,
        String subject,
        String message,
        NotificationStatus status,
        LocalDateTime createdAt
) {}

