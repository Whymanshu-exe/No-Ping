package com.notification.service;

import com.notification.dto.*;
import com.notification.model.*;
import com.notification.enums.*;

import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.NoSuchElementException;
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

    public List<NotificationResponse> getAllNotifications(){

        return notifications.values().stream().map(this::convertToResponse).toList();
    }

    private NotificationResponse convertToResponse(Notification notification){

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

    public NotificationResponse getNotificationById(UUID id) {
        Notification notification = notifications.get(id);

        if (notification == null) {
            throw new NoSuchElementException("Notification not found");
        }
        return convertToResponse(notification);
    }

    public NotificationResponse updateStatus(
            UUID id,NotificationStatus newStatus){

        Notification notification = notifications.get(id);

        if(notification == null ){
            throw new NoSuchElementException("Notification not found");
        }

        NotificationStatus currentStatus = notification.getStatus();


            boolean validTransition = switch(currentStatus){
            case PENDING ->
                    newStatus == NotificationStatus.PROCESSING;
            case PROCESSING ->
                newStatus == NotificationStatus.SENT ||
                newStatus == NotificationStatus.FAILED;
            case FAILED ->
                newStatus == NotificationStatus.PROCESSING;
            case SENT -> false;
        };

            if(!validTransition){
                throw new IllegalStateException("invalid status transition:  "+ currentStatus + " -> "+newStatus);
            }
        notification.setStatus(newStatus);
        return convertToResponse(notification);
    }
}