package com.notification.service;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import com.notification.model.Notification;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.PublishRequest;
import software.amazon.awssdk.services.sns.model.PublishResponse;


@Service
public class SNSService {
    private final SnsClient snsClient;
    private final ObjectMapper objectMapper;

    @Value("${aws.sns.topic-arn}")
    private String topicArn;

    public SNSService(
            SnsClient snsClient,
            ObjectMapper objectMapper) {
        this.snsClient =  snsClient;
        this.objectMapper = objectMapper;
    }

    public String publishNotification(Notification notification){
        try{
            String message = objectMapper.writeValueAsString(notification);

            PublishRequest request = PublishRequest.builder()
                    .topicArn(topicArn)
                    .message(message)
                    .build();

            PublishResponse response = snsClient.publish(request);

            return response.messageId();
        }
        catch (JacksonException exception){
            throw new RuntimeException("Failed to serialize notification",exception);
        }
    }

}
