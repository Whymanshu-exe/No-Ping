package com.notification.controllers;

import com.notification.dto.*;
import com.notification.service.NotificationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import com.notification.enums.NotificationStatus;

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
            @Valid @RequestBody NotificationRequest request)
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
//pathvariable annotation extracts id from url
//requestparameter extracts query parameter

    @PatchMapping("/{id}/status")
    public ResponseEntity<NotificationResponse> updateStatus(
            @PathVariable UUID id, @RequestParam NotificationStatus status
    )

    {
        NotificationResponse response = notificationService.updateStatus(id, status);
        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteNotification(@PathVariable UUID id){

        notificationService.deleteNotification(id);

        return ResponseEntity.noContent().build();
    }

    @GetMapping("/recipient/{recipient}")
    public ResponseEntity<List<NotificationResponse>> getByRecipient(
            @PathVariable String recipient) {
        return ResponseEntity.ok(
                notificationService.getNotificationsByRecipient(recipient));
    }

    @GetMapping("/status/{status}")
    public ResponseEntity<List<NotificationResponse>> getByStatus(
            @PathVariable NotificationStatus status) {

        return ResponseEntity.ok(
                notificationService.getNotificationsByStatus(status)
        );
    }
}