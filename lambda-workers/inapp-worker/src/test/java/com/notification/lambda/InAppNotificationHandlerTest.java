package com.notification.lambda;

import com.amazonaws.services.lambda.runtime.events.SQSEvent;
import com.amazonaws.services.lambda.runtime.events.SQSBatchResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.ConditionalCheckFailedException;
import software.amazon.awssdk.services.dynamodb.model.GetItemRequest;
import software.amazon.awssdk.services.dynamodb.model.GetItemResponse;
import software.amazon.awssdk.services.dynamodb.model.UpdateItemRequest;
import software.amazon.awssdk.services.dynamodb.model.UpdateItemResponse;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class InAppNotificationHandlerTest {
    private DynamoDbClient dynamoDbClient;
    private InAppNotificationHandler handler;

    @BeforeEach
    void setUp() {
        dynamoDbClient = mock(DynamoDbClient.class);
        handler = new InAppNotificationHandler(dynamoDbClient, "Notification");
    }

    @Test
    void marksValidInAppNotificationSent() {
        SQSBatchResponse response = handler.handleRequest(event(notification()), null);

        assertEquals(0, response.getBatchItemFailures().size());
        verify(dynamoDbClient, times(2)).updateItem(any(UpdateItemRequest.class));
    }

    @Test
    void recoversNotificationAlreadyInProcessing() {
        doThrow(mock(ConditionalCheckFailedException.class))
                .doReturn(UpdateItemResponse.builder().build())
                .when(dynamoDbClient)
                .updateItem(any(UpdateItemRequest.class));
        org.mockito.Mockito.when(dynamoDbClient.getItem(any(GetItemRequest.class)))
                .thenReturn(GetItemResponse.builder()
                        .item(Map.of("status", AttributeValue.builder().s("PROCESSING").build()))
                        .build());

        SQSBatchResponse response = handler.handleRequest(event(notification()), null);

        assertEquals(0, response.getBatchItemFailures().size());
        verify(dynamoDbClient, times(2)).updateItem(any(UpdateItemRequest.class));
    }

    @Test
    void reportsMalformedMessageAsBatchFailure() {
        SQSBatchResponse response = handler.handleRequest(event("{"), null);

        assertEquals(List.of("message-1"), response.getBatchItemFailures().stream()
                .map(SQSBatchResponse.BatchItemFailure::getItemIdentifier)
                .toList());
        verify(dynamoDbClient, never()).updateItem(any(UpdateItemRequest.class));
    }

    private static String notification() {
        return """
                {"id":"15da5ed1-080b-4b13-9475-72d79832a3e4","recipient":"user-123",\
                "channel":"IN_APP","message":"Welcome"}""";
    }

    private static SQSEvent event(String body) {
        SQSEvent.SQSMessage record = new SQSEvent.SQSMessage();
        record.setMessageId("message-1");
        record.setBody(body);
        SQSEvent event = new SQSEvent();
        event.setRecords(List.of(record));
        return event;
    }
}
