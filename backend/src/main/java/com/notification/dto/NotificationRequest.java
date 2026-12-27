package com.notification.dto;

import com.notification.model.NotificationChannel;

public record NotificationRequest(
        String recipient,
        NotificationChannel channel,
        String subject,
        String message
){}