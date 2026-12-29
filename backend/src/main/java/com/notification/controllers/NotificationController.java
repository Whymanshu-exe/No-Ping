package com.notification.controllers;

import com.notification.dto.*;
import com.notification.service.NotificationService;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("api/notifications")
public class NotificationController{
    private final NotificationService notificationService;

    public NotificationController(
            NotificationService notificationService){
        this.notificationService=notificationService;
    }

    @PostMapping
    public ResponseEntity<NotificationResponse> createNotification(
            @RequestBody NotificationRequest request)
    {
        NotificationResponse response = notificationService.createNotification(request);

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    public ResponseEntity<List<NotificationResponse>> getAllNotification(){

        return ResponseEntity.ok(
                notificationService.getAllNotifications()
        );
    }

    @GetMapping("/{id}")
    public ResponseEntity<NotificationResponse> getNotificationBYId(
            @PathVariable UUID id) {
        return ResponseEntity.ok(notificationService.getNotificationById(id));
    }
}