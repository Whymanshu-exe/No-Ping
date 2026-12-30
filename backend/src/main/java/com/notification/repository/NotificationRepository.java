package com.notification.repository;

import com.notification.enums.NotificationStatus;
import com.notification.model.Notification;
import com.notification.model.NotificationChannel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.DeleteItemRequest;
import software.amazon.awssdk.services.dynamodb.model.GetItemRequest;
import software.amazon.awssdk.services.dynamodb.model.GetItemResponse;
import software.amazon.awssdk.services.dynamodb.model.PutItemRequest;
import software.amazon.awssdk.services.dynamodb.model.QueryRequest;
import software.amazon.awssdk.services.dynamodb.model.QueryResponse;
import software.amazon.awssdk.services.dynamodb.model.ScanRequest;
import software.amazon.awssdk.services.dynamodb.model.ScanResponse;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
public class NotificationRepository {
    private final DynamoDbClient dynamoDbClient;
    private final String tableName;

    public NotificationRepository(
            DynamoDbClient dynamoDbClient,
            @Value("${aws.dynamodb.table}") String tableName) {
        this.dynamoDbClient = dynamoDbClient;
        this.tableName = tableName;
    }

    public void save(Notification notification) {
        Map<String, AttributeValue> item = new HashMap<>();
        item.put("id", stringValue(notification.getId().toString()));
        item.put("recipient", stringValue(notification.getRecipient()));
        item.put("channel", stringValue(notification.getChannel().name()));
        if (notification.getSubject() != null) {
            item.put("subject", stringValue(notification.getSubject()));
        }
        item.put("message", stringValue(notification.getMessage()));
        item.put("status", stringValue(notification.getStatus().name()));
        item.put("createdAt", stringValue(notification.getCreatedAt().toString()));

        dynamoDbClient.putItem(PutItemRequest.builder()
                .tableName(tableName)
                .item(item)
                .build());
    }

    public Optional<Notification> findById(UUID id) {
        GetItemResponse response = dynamoDbClient.getItem(GetItemRequest.builder()
                .tableName(tableName)
                .key(Map.of("id", stringValue(id.toString())))
                .build());

        if (response.item().isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(mapToNotification(response.item()));
    }

    public List<Notification> findAll() {
        List<Notification> notifications = new ArrayList<>();
        Map<String, AttributeValue> lastEvaluatedKey = null;

        do {
            ScanRequest.Builder request = ScanRequest.builder().tableName(tableName);
            if (lastEvaluatedKey != null && !lastEvaluatedKey.isEmpty()) {
                request.exclusiveStartKey(lastEvaluatedKey);
            }

            ScanResponse response = dynamoDbClient.scan(request.build());
            response.items().stream()
                    .map(this::mapToNotification)
                    .forEach(notifications::add);
            lastEvaluatedKey = response.lastEvaluatedKey();
        } while (lastEvaluatedKey != null && !lastEvaluatedKey.isEmpty());

        return notifications;
    }

    public void update(Notification notification) {
        Map<String, AttributeValue> item = new HashMap<>();
        item.put("id", stringValue(notification.getId().toString()));
        item.put("recipient", stringValue(notification.getRecipient()));
        item.put("channel", stringValue(notification.getChannel().name()));
        if (notification.getSubject() != null) {
            item.put("subject", stringValue(notification.getSubject()));
        }
        item.put("message", stringValue(notification.getMessage()));
        item.put("status", stringValue(notification.getStatus().name()));
        item.put("createdAt", stringValue(notification.getCreatedAt().toString()));

        dynamoDbClient.putItem(PutItemRequest.builder()
                .tableName(tableName)
                .item(item)
                .conditionExpression("attribute_exists(id)")
                .build());
    }

    public void delete(UUID id) {
        dynamoDbClient.deleteItem(DeleteItemRequest.builder()
                .tableName(tableName)
                .key(Map.of("id", stringValue(id.toString())))
                .conditionExpression("attribute_exists(id)")
                .build());
    }

    private Notification mapToNotification(Map<String, AttributeValue> item) {
        Notification notification = new Notification();
        notification.setId(UUID.fromString(item.get("id").s()));
        notification.setRecipient(item.get("recipient").s());
        notification.setChannel(NotificationChannel.valueOf(item.get("channel").s()));
        notification.setSubject(item.containsKey("subject") ? item.get("subject").s() : null);
        notification.setMessage(item.get("message").s());
        notification.setStatus(NotificationStatus.valueOf(item.get("status").s()));
        notification.setCreatedAt(LocalDateTime.parse(item.get("createdAt").s()));
        return notification;
    }

    public List<Notification> findByRecipient(String recipient) {

        QueryResponse response = dynamoDbClient.query(
                QueryRequest.builder()
                        .tableName(tableName)
                        .indexName("RecipientIndex")
                        .keyConditionExpression("recipient = :recipient")
                        .expressionAttributeValues(
                                Map.of(
                                        ":recipient",
                                        AttributeValue.builder()
                                                .s(recipient)
                                                .build()
                                )
                        )
                        .build()
        );

        return response.items()
                .stream()
                .map(this::mapToNotification)
                .toList();
    }

    public List<Notification> findByStatus(NotificationStatus status) {

        QueryResponse response = dynamoDbClient.query(
                QueryRequest.builder()
                        .tableName(tableName)
                        .indexName("StatusIndex")
                        .keyConditionExpression("#status = :status")
                        .expressionAttributeNames(
                                Map.of("#status", "status")
                        )
                        .expressionAttributeValues(
                                Map.of(
                                        ":status",
                                        AttributeValue.builder()
                                                .s(status.name())
                                                .build()
                                )
                        )
                        .build()
        );

        return response.items()
                .stream()
                .map(this::mapToNotification)
                .toList();
    }

    private AttributeValue stringValue(String value) {
        return AttributeValue.builder().s(value).build();
    }
}
