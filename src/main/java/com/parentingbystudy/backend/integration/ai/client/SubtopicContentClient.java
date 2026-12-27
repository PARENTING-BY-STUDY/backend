package com.parentingbystudy.backend.integration.ai.client;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.io.IOException;
import java.time.Duration;
import java.util.List;

// 소주제 학습 콘텐츠 생성 요청 (AI-API-003)
@Slf4j
@Component
public class SubtopicContentClient {

    // AI 서버 요청 도구, 서비스 토큰
    private final RestClient client;
    private final String token;

    public SubtopicContentClient(@Value("${app.ai.base-url}") String baseUrl,
                                 @Value("${app.ai.service-token}") String token,
                                 @Value("${app.ai.connect-timeout}") Duration connectTimeout,
                                 @Value("${app.content-generation.read-timeout}") Duration readTimeout) {
        // AI 서버 무응답 시 무한 대기 방지
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeout);
        factory.setReadTimeout(readTimeout);
        this.client = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
        this.token = token;
    }

    // 소주제 1개의 콘텐츠 생성 요청 (접수만 확인, 결과는 AI 서버가 DB에 기록)
    public void requestGeneration(long sourceId, long attemptId, long subtopicId, List<String> conceptKeys) {
        try {
            ResponseEntity<Void> response = client.post()
                    .uri("/internal/ai/v1/subtopic-content-generations")
                    .headers(headers -> headers.setBearerAuth(token))
                    .header("X-Source-Attempt-Id", String.valueOf(attemptId))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new GenerationRequest(String.valueOf(subtopicId), List.of(String.valueOf(sourceId)), conceptKeys))
                    .retrieve()
                    .toBodilessEntity();

            // 202만 접수로 인정
            if (!response.getStatusCode().isSameCodeAs(HttpStatus.ACCEPTED)) {
                log.warn("콘텐츠 생성 요청 실패: 예상하지 못한 응답. subtopicId={}, attemptId={}, status={}",
                        subtopicId, attemptId, response.getStatusCode().value());
                throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
            }
        } catch (RestClientResponseException exception) {
            int status = exception.getStatusCode().value();
            log.warn("콘텐츠 생성 요청 실패: AI 서버 오류 응답. subtopicId={}, attemptId={}, status={}", subtopicId, attemptId, status);
            throw new BusinessException(toErrorCode(status));
        } catch (RestClientException exception) {
            log.warn("콘텐츠 생성 요청 실패: AI 서버 연결 실패 또는 시간 초과. subtopicId={}, attemptId={}, cause={}",
                    subtopicId, attemptId, exception.getMostSpecificCause().getClass().getSimpleName());
            // 연결 실패·시간 초과만 재시도 대상
            throw new BusinessException(exception.contains(IOException.class)
                    ? ErrorCode.AI_SERVICE_UNAVAILABLE : ErrorCode.INTERNAL_SERVER_ERROR);
        }
    }

    // 400·401·403은 서버 간 호출 문제이므로 서버 오류로 처리
    private static ErrorCode toErrorCode(int status) {
        return switch (status) {
            // 502·504는 AI 서버 앞의 프록시가 보내는 일시적 장애
            case 502, 503, 504 -> ErrorCode.AI_SERVICE_UNAVAILABLE;
            default -> ErrorCode.INTERNAL_SERVER_ERROR;
        };
    }

    private record GenerationRequest(String subtopicId, List<String> documentIds, List<String> conceptRefs) {
    }
}