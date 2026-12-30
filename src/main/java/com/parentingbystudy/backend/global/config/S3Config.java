package com.parentingbystudy.backend.global.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

import java.time.Duration;

// S3 연결 설정
@Configuration
public class S3Config {

    // S3가 응답하지 않을 때 업로드 요청이 계속 기다리지 않도록 제한
    private static final Duration CALL_TIMEOUT = Duration.ofSeconds(30);

    @Bean
    public S3Client s3Client(@Value("${app.document.s3-region}") String region) {
        return S3Client.builder()
                .region(Region.of(region))
                .overrideConfiguration(config -> config.apiCallTimeout(CALL_TIMEOUT))
                .build();
    }
}