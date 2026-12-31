package com.notification.service;

import com.notification.dto.*;
import com.notification.model.*;
import com.notification.enums.*;
import com.notification.repository.NotificationRepository;

import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;

@Service
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final SNSService snsService;

    public NotificationService(
            NotificationRepository notificationRepository,SNSService snsService) {

        this.notificationRepository = notificationRepository;
        this.snsService = snsService;
    }


    // CREATE NOTIFICATION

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

        notificationRepository.save(notification);
        String messageId = snsService.publishNotification(notification);
        System.out.println("SNS message ID:"+ messageId );

        return convertToResponse(notification);
    }


    // GET ALL NOTIFICATIONS

    public List<NotificationResponse> getAllNotifications() {

        return notificationRepository.findAll()
                .stream()
                .map(this::convertToResponse)
                .toList();
    }


    // GET NOTIFICATION BY ID

    public NotificationResponse getNotificationById(UUID id) {

        Notification notification = notificationRepository.findById(id)
                .orElseThrow(() ->
                        new NoSuchElementException("Notification not found")
                );

        return convertToResponse(notification);
    }


    // UPDATE STATUS

    public NotificationResponse updateStatus(
            UUID id,
            NotificationStatus newStatus) {

        Notification notification = notificationRepository.findById(id)
                .orElseThrow(() ->
                        new NoSuchElementException("Notification not found")
                );

        NotificationStatus currentStatus = notification.getStatus();

        boolean validTransition = switch (currentStatus) {

            case PENDING ->
                    newStatus == NotificationStatus.PROCESSING;

            case PROCESSING ->
                    newStatus == NotificationStatus.SENT ||
                            newStatus == NotificationStatus.FAILED;

            case FAILED ->
                    newStatus == NotificationStatus.PROCESSING;

            case SENT -> false;
        };

        if (!validTransition) {
            throw new IllegalStateException(
                    "Invalid status transition: "
                            + currentStatus + " -> " + newStatus
            );
        }

        notification.setStatus(newStatus);

        notificationRepository.update(notification);

        return convertToResponse(notification);
    }


    // DELETE NOTIFICATION

    public void deleteNotification(UUID id) {

        notificationRepository.findById(id)
                .orElseThrow(() ->
                        new NoSuchElementException("Notification not found")
                );

        notificationRepository.delete(id);
    }


    // ENTITY TO RESPONSE DTO

    private NotificationResponse convertToResponse(
            Notification notification) {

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

    public List<NotificationResponse> getNotificationsByRecipient(
            String recipient) {

        return notificationRepository.findByRecipient(recipient)
                .stream()
                .map(this::convertToResponse)
                .toList();
    }

    public List<NotificationResponse> getNotificationsByStatus(
            NotificationStatus status) {

        return notificationRepository.findByStatus(status)
                .stream()
                .map(this::convertToResponse)
                .toList();
    }
}