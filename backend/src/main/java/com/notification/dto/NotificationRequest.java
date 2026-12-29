package com.notification.dto;

import com.notification.model.NotificationChannel;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record NotificationRequest(

        @NotBlank(message = "Recipient cannot be empty")
        String recipient,

        @NotNull(message = "Notification channel is required")
        NotificationChannel channel,
        @Size(max=150,message="subject cannot exceed 150 characters")
        String subject,
        @NotBlank(message="Message cannot exceed 5000 characters")
        String message
){}