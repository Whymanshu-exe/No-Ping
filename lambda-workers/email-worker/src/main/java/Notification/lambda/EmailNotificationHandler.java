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
import software.amazon.awssdk.services.sesv2.SesV2Client;
import software.amazon.awssdk.services.sesv2.model.Body;
import software.amazon.awssdk.services.sesv2.model.Content;
import software.amazon.awssdk.services.sesv2.model.Destination;
import software.amazon.awssdk.services.sesv2.model.EmailContent;
import software.amazon.awssdk.services.sesv2.model.SendEmailRequest;
import software.amazon.awssdk.services.sesv2.model.SesV2Exception;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class EmailNotificationHandler
        implements RequestHandler<SQSEvent, SQSBatchResponse> {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final DynamoDbClient dynamoDbClient;
    private final SesV2Client sesClient;
    private final String tableName;
    private final String senderEmail;

    public EmailNotificationHandler() {
        String region = System.getenv().getOrDefault("AWS_REGION", "ap-southeast-2");
        this.dynamoDbClient = DynamoDbClient.builder()
                .region(Region.of(region))
                .credentialsProvider(DefaultCredentialsProvider.create())
                .build();
        this.sesClient = SesV2Client.builder()
                .region(Region.of(region))
                .credentialsProvider(DefaultCredentialsProvider.create())
                .build();
        this.tableName = System.getenv().getOrDefault("DYNAMODB_TABLE", "Notification");
        this.senderEmail = requiredEnvironmentVariable("SES_FROM_EMAIL");
    }

    public EmailNotificationHandler(
            DynamoDbClient dynamoDbClient,
            SesV2Client sesClient,
            String tableName,
            String senderEmail) {
        this.dynamoDbClient = dynamoDbClient;
        this.sesClient = sesClient;
        this.tableName = tableName;
        this.senderEmail = senderEmail;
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
        String recipient = requiredText(notification, "recipient");
        String subject = requiredText(notification, "subject");
        String message = requiredText(notification, "message");
        if (!"EMAIL".equals(requiredText(notification, "channel"))) {
            throw new IllegalArgumentException("Notification channel must be EMAIL");
        }
        UUID.fromString(id);

        if (!claimNotification(id, context)) {
            return;
        }

        try {
            sesClient.sendEmail(SendEmailRequest.builder()
                    .fromEmailAddress(senderEmail)
                    .destination(Destination.builder().toAddresses(recipient).build())
                    .content(EmailContent.builder()
                            .simple(software.amazon.awssdk.services.sesv2.model.Message.builder()
                                    .subject(Content.builder().data(subject).build())
                                    .body(Body.builder()
                                            .text(Content.builder().data(message).build())
                                            .build())
                                    .build())
                            .build())
                    .build());
        } catch (RuntimeException deliveryException) {
            if (deliveryException instanceof SesV2Exception sesException
                    && sesException.statusCode() >= 400
                    && sesException.statusCode() < 500) {
                markStatus(id, "FAILED");
            } else {
                log(context, "SES outcome is uncertain for notification " + id
                        + "; retaining PROCESSING to prevent a duplicate send");
            }
            throw deliveryException;
        }

        markStatus(id, "SENT");
        log(context, "Email accepted by SES for notification " + id
                + ", recipient " + recipient + ", subject " + subject
                + ", message: " + message);
    }

    private boolean claimNotification(String id, Context context) {
        try {
            dynamoDbClient.updateItem(UpdateItemRequest.builder()
                    .tableName(tableName)
                    .key(Map.of("id", AttributeValue.builder().s(id).build()))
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

    private static String requiredEnvironmentVariable(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Environment variable " + name + " is required");
        }
        return value;
    }

    private static void log(Context context, String message) {
        if (context != null) {
            context.getLogger().log(message + System.lineSeparator());
        }
    }
}