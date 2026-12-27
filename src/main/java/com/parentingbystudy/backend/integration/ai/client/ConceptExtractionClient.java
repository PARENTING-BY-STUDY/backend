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

// 개념 추출 요청 (AI-API-002)
@Slf4j
@Component
public class ConceptExtractionClient {

    // AI 서버 요청 도구, 서비스 토큰
    private final RestClient client;
    private final String token;

    public ConceptExtractionClient(@Value("${app.ai.base-url}") String baseUrl,
                                   @Value("${app.ai.service-token}") String token,
                                   @Value("${app.ai.connect-timeout}") Duration connectTimeout,
                                   @Value("${app.concept-extraction.read-timeout}") Duration readTimeout) {
        // AI 서버 무응답 시 무한 대기 방지
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeout);
        factory.setReadTimeout(readTimeout);
        this.client = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
        this.token = token;
    }

    // AI 서버가 분석 결과를 저장하고 응답할 때까지 대기
    public void extract(long sourceId, long attemptId) {
        try {
            ResponseEntity<Void> response = client.post()
                    .uri("/internal/ai/v1/concept-extractions")
                    .headers(headers -> headers.setBearerAuth(token))
                    .header("X-Source-Attempt-Id", String.valueOf(attemptId))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new ExtractionRequest(String.valueOf(sourceId)))
                    .retrieve()
                    .toBodilessEntity();

            // 200만 저장 완료로 인정
            if (!response.getStatusCode().isSameCodeAs(HttpStatus.OK)) {
                log.warn("개념 추출 요청 실패: 예상하지 못한 응답. sourceId={}, attemptId={}, status={}",
                        sourceId, attemptId, response.getStatusCode().value());
                throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
            }
        } catch (RestClientResponseException exception) {
            int status = exception.getStatusCode().value();
            log.warn("개념 추출 요청 실패: AI 서버 오류 응답. sourceId={}, attemptId={}, status={}", sourceId, attemptId, status);
            throw new BusinessException(toErrorCode(status));
        } catch (RestClientException exception) {
            log.warn("개념 추출 요청 실패: AI 서버 연결 실패 또는 시간 초과. sourceId={}, attemptId={}, cause={}",
                    sourceId, attemptId, exception.getMostSpecificCause().getClass().getSimpleName());
            // 연결 실패·시간 초과만 재시도 대상
            throw new BusinessException(exception.contains(IOException.class)
                    ? ErrorCode.AI_SERVICE_UNAVAILABLE : ErrorCode.INTERNAL_SERVER_ERROR);
        }
    }

    // 400·401·403은 서버 간 호출 문제이므로 서버 오류로 처리
    private static ErrorCode toErrorCode(int status) {
        return switch (status) {
            case 404 -> ErrorCode.DOCUMENT_NOT_FOUND;
            case 422 -> ErrorCode.AI_INPUT_UNPROCESSABLE;
            // 502·504는 AI 서버 앞의 프록시가 보내는 일시적 장애
            case 502, 503, 504 -> ErrorCode.AI_SERVICE_UNAVAILABLE;
            default -> ErrorCode.INTERNAL_SERVER_ERROR;
        };
    }

    private record ExtractionRequest(String documentId) {
    }
}
