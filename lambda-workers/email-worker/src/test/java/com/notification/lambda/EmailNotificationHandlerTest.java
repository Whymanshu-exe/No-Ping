package com.notification.lambda;

import com.amazonaws.services.lambda.runtime.events.SQSEvent;
import com.amazonaws.services.lambda.runtime.events.SQSBatchResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.ConditionalCheckFailedException;
import software.amazon.awssdk.services.dynamodb.model.GetItemRequest;
import software.amazon.awssdk.services.dynamodb.model.GetItemResponse;
import software.amazon.awssdk.services.dynamodb.model.UpdateItemRequest;
import software.amazon.awssdk.services.sesv2.SesV2Client;
import software.amazon.awssdk.services.sesv2.model.SendEmailRequest;
import software.amazon.awssdk.services.sesv2.model.SesV2Exception;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EmailNotificationHandlerTest {
    private DynamoDbClient dynamoDbClient;
    private SesV2Client sesClient;
    private EmailNotificationHandler handler;

    @BeforeEach
    void setUp() {
        dynamoDbClient = mock(DynamoDbClient.class);
        sesClient = mock(SesV2Client.class);
        handler = new EmailNotificationHandler(
                dynamoDbClient, sesClient, "Notification", "sender@example.com");
    }

    @Test
    void sendsEmailAndReturnsNoBatchFailures() {
        SQSBatchResponse response = handler.handleRequest(
                event("{\"Message\":\"" + escape(notification()) + "\"}"), null);

        assertEquals(0, response.getBatchItemFailures().size());
        verify(sesClient).sendEmail(any(SendEmailRequest.class));
        verify(dynamoDbClient, times(2)).updateItem(any(
                UpdateItemRequest.class));
    }

    @Test
    void skipsNotificationAlreadyMarkedSent() {
        doThrow(mock(ConditionalCheckFailedException.class))
                .when(dynamoDbClient)
                .updateItem(any(UpdateItemRequest.class));
        when(dynamoDbClient.getItem(any(GetItemRequest.class)))
                .thenReturn(GetItemResponse.builder()
                        .item(Map.of("status", software.amazon.awssdk.services.dynamodb.model.AttributeValue
                                .builder().s("SENT").build()))
                        .build());

        SQSBatchResponse response = handler.handleRequest(event(notification()), null);

        assertEquals(0, response.getBatchItemFailures().size());
        verify(sesClient, never()).sendEmail(any(SendEmailRequest.class));
    }

    @Test
    void marksDeliveryFailureAndRequestsSqsRetry() {
        doThrow(SesV2Exception.builder()
                        .message("SES rejected the message")
                        .statusCode(400)
                        .build())
                .when(sesClient)
                .sendEmail(any(SendEmailRequest.class));

        SQSBatchResponse response = handler.handleRequest(event(notification()), null);

        assertEquals(List.of("message-1"), response.getBatchItemFailures().stream()
                .map(SQSBatchResponse.BatchItemFailure::getItemIdentifier)
                .toList());
        verify(dynamoDbClient, times(2)).updateItem(any(UpdateItemRequest.class));
    }

    @Test
    void keepsProcessingWhenSesOutcomeIsUncertain() {
        doThrow(new RuntimeException("connection timed out"))
                .when(sesClient)
                .sendEmail(any(SendEmailRequest.class));

        SQSBatchResponse response = handler.handleRequest(event(notification()), null);

        assertEquals(List.of("message-1"), response.getBatchItemFailures().stream()
                .map(SQSBatchResponse.BatchItemFailure::getItemIdentifier)
                .toList());
        verify(dynamoDbClient).updateItem(any(UpdateItemRequest.class));
    }

    @Test
    void reportsInvalidRecordForRetry() {
        SQSBatchResponse response = handler.handleRequest(event("{"), null);

        assertEquals(List.of("message-1"), response.getBatchItemFailures().stream()
                .map(SQSBatchResponse.BatchItemFailure::getItemIdentifier)
                .toList());
        verify(sesClient, never()).sendEmail(any(SendEmailRequest.class));
    }

    private static SQSEvent event(String body) {
        SQSEvent.SQSMessage record = new SQSEvent.SQSMessage();
        record.setMessageId("message-1");
        record.setBody(body);
        SQSEvent event = new SQSEvent();
        event.setRecords(List.of(record));
        return event;
    }

    private static String notification() {
        return """
                {"id":"15da5ed1-080b-4b13-9475-72d79832a3e4","recipient":"user@example.com",\
                "channel":"EMAIL","subject":"Hello","message":"Welcome"}""";
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
