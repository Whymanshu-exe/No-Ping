package com.notification.lambda;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.amazonaws.services.lambda.runtime.events.SQSEvent;
import com.amazonaws.services.lambda.runtime.events.SQSBatchResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.ConditionalCheckFailedException;
import software.amazon.awssdk.services.dynamodb.model.GetItemRequest;
import software.amazon.awssdk.services.dynamodb.model.UpdateItemRequest;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class SmsNotificationHandler implements RequestHandler<SQSEvent, SQSBatchResponse> {
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final DynamoDbClient dynamoDbClient;
    private final String tableName;

    public SmsNotificationHandler() {
        String region = System.getenv().getOrDefault("AWS_REGION", "ap-southeast-2");
        this.dynamoDbClient = DynamoDbClient.builder()
                .region(Region.of(region))
                .credentialsProvider(DefaultCredentialsProvider.create())
                .build();
        this.tableName = System.getenv().getOrDefault("DYNAMODB_TABLE", "Notification");
    }

    public SmsNotificationHandler(DynamoDbClient dynamoDbClient, String tableName) {
        this.dynamoDbClient = dynamoDbClient;
        this.tableName = tableName;
    }

    @Override
    public SQSBatchResponse handleRequest(SQSEvent event, Context context) {
        List<SQSBatchResponse.BatchItemFailure> failures = new ArrayList<>();
        for (SQSEvent.SQSMessage record : event.getRecords()) {
            try {
                process(record.getBody(), context);
            } catch (Exception e) {
                log(context, "SQS record " + record.getMessageId()
                        + " failed: " + e.getMessage());
                failures.add(new SQSBatchResponse.BatchItemFailure(record.getMessageId()));
            }
        }
        return new SQSBatchResponse(failures);
    }

    private void process(String body, Context context) throws Exception {
        JsonNode envelope = objectMapper.readTree(body);
        JsonNode notification = envelope.has("Message")
                ? objectMapper.readTree(envelope.get("Message").asText())
                : envelope;
        String id = requiredText(notification, "id");
        requiredText(notification, "recipient");
        requiredText(notification, "message");
        if (!"SMS".equals(requiredText(notification, "channel"))) {
            throw new IllegalArgumentException("Notification channel must be SMS");
        }
        UUID.fromString(id);

        if (!claimNotification(id, context)) {
            return;
        }

        markStatus(id, "FAILED");
        log(context, "SMS provider is not configured; notification " + id
                + " was marked FAILED without sending");
    }

    private boolean claimNotification(String id, Context context) {
        try {
            dynamoDbClient.updateItem(UpdateItemRequest.builder()
                    .tableName(tableName)
                    .key(Map.of("id", value(id)))
                    .updateExpression("SET #status = :processing")
                    .conditionExpression("#status = :pending OR #status = :failed")
                    .expressionAttributeNames(Map.of("#status", "status"))
                    .expressionAttributeValues(Map.of(
                            ":processing", value("PROCESSING"),
                            ":pending", value("PENDING"),
                            ":failed", value("FAILED")))
                    .build());
            return true;
        } catch (ConditionalCheckFailedException e) {
            String status = dynamoDbClient.getItem(GetItemRequest.builder()
                            .tableName(tableName)
                            .key(Map.of("id", value(id)))
                            .consistentRead(true)
                            .build())
                    .item()
                    .getOrDefault("status", value("MISSING"))
                    .s();
            if ("PROCESSING".equals(status) || "SENT".equals(status)) {
                log(context, "Skipping notification " + id + " with status " + status);
                return false;
            }
            throw new IllegalStateException(
                    "Notification " + id + " cannot be claimed from status " + status, e);
        }
    }

    private void markStatus(String id, String status) {
        dynamoDbClient.updateItem(UpdateItemRequest.builder()
                .tableName(tableName)
                .key(Map.of("id", value(id)))
                .updateExpression("SET #status = :status")
                .conditionExpression("#status = :processing")
                .expressionAttributeNames(Map.of("#status", "status"))
                .expressionAttributeValues(Map.of(
                        ":status", value(status),
                        ":processing", value("PROCESSING")))
                .build());
    }

    private static String requiredText(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || !value.isTextual() || value.asText().isBlank()) {
            throw new IllegalArgumentException("Notification field '" + field + "' is required");
        }
        return value.asText();
    }

    private static AttributeValue value(String text) {
        return AttributeValue.builder().s(text).build();
    }

    private static void log(Context context, String message) {
        if (context != null) {
            context.getLogger().log(message + System.lineSeparator());
        }
    }
}
