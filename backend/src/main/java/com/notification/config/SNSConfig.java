package com.notification.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sns.SnsClient;


@Configuration
public class SNSConfig {

    @Value("${aws.region}")
    private String region;

    @Bean
    public SnsClient snsClient(AwsCredentialsProvider awsCredentialsProvider){
        return SnsClient.builder()
                .region(Region.of(region))
                .credentialsProvider(awsCredentialsProvider).build();
    }
}
