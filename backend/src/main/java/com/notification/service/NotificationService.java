package com.notification.service;

import com.notification.dto.*;
import com.notification.model.*;
import com.notification.enums.*;

import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class NotificationService{

    private final ConcurrentHashMap<UUID,Notification> notifications = new ConcurrentHashMap<>();

    public NotificationResponse createNotification(
            NotificationRequest request) {

        Notification notification = new Notification();

        notification.setId(UUID.randomUUID());
        notification.setRecipient(request.recipient());
        notification.setChannel(request.channel());
        notification.setSubject(request.subject());
        notification.setMessage(request.message());
        notification.setStatus(NotificationStatus.PENDING);
        notification.setCreatedAt(LocalDateTime.now());

        notifications.put(notification.getId(),notification);

        return new NotificationResponse(
                notification.getId(),
                notification.getRecipient(),
                notification.getChannel(),
                notification.getSubject(),
                notification.getMessage(),
                notification.getStatus(),
                notification.getCreatedAt()
        );

    }
}