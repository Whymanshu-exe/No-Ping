package com.notification.lambda;

import com.amazonaws.services.lambda.runtime.events.SQSEvent;
import com.amazonaws.services.lambda.runtime.events.SQSBatchResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.UpdateItemRequest;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class SmsNotificationHandlerTest {
    private DynamoDbClient dynamoDbClient;
    private SmsNotificationHandler handler;

    @BeforeEach
    void setUp() {
        dynamoDbClient = mock(DynamoDbClient.class);
        handler = new SmsNotificationHandler(dynamoDbClient, "Notification");
    }

    @Test
    void parsesSmsAndMarksItFailedUntilProviderIsConfigured() {
        SQSBatchResponse response = handler.handleRequest(
                event("{\"Message\":\"{\\\"id\\\":\\\"15da5ed1-080b-4b13-9475-72d79832a3e4\\\","
                        + "\\\"recipient\\\":\\\"+61400111222\\\",\\\"channel\\\":\\\"SMS\\\","
                        + "\\\"message\\\":\\\"Hello\\\"}\"}"), null);

        assertEquals(0, response.getBatchItemFailures().size());
        verify(dynamoDbClient, times(2)).updateItem(any(UpdateItemRequest.class));
    }

    @Test
    void reportsMalformedMessageAsBatchFailure() {
        SQSBatchResponse response = handler.handleRequest(event("{"), null);

        assertEquals(List.of("message-1"), response.getBatchItemFailures().stream()
                .map(SQSBatchResponse.BatchItemFailure::getItemIdentifier)
                .toList());
        verify(dynamoDbClient, org.mockito.Mockito.never())
                .updateItem(any(UpdateItemRequest.class));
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
