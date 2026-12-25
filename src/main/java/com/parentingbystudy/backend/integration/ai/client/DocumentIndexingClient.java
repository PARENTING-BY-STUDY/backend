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

// 색인(원문 분할·임베딩) 시작 요청 (AI-API-001)
@Slf4j
@Component
public class DocumentIndexingClient {

    // AI 서버에 요청을 보내는 도구
    private final RestClient client;
    // AI 서버와 공유하는 서비스 토큰
    private final String token;

    public DocumentIndexingClient(@Value("${app.ai.base-url}") String baseUrl,
                                  @Value("${app.ai.service-token}") String token,
                                  @Value("${app.ai.connect-timeout}") Duration connectTimeout,
                                  @Value("${app.ai.indexing-read-timeout}") Duration readTimeout) {

        // AI 서버 무응답 시 무한 대기를 막는다.
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeout);
        factory.setReadTimeout(readTimeout);
        this.client = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
        this.token = token;
    }

    // 색인 시작만 요청한다. 완료·실패 결과는 콜백으로 받는다. (AI-API-006)
    public void requestIndexing(long sourceId, long attemptId, String storageKey) {
        try {
            ResponseEntity<Void> response = client.post()
                    .uri("/internal/ai/v1/document-indexing")
                    .headers(headers -> headers.setBearerAuth(token))
                    .header("X-Source-Attempt-Id", String.valueOf(attemptId))
                    .contentType(MediaType.APPLICATION_JSON)
                    // documentId는 회원 과목 ID가 아닌 공통 자료 ID다.
                    .body(new IndexingRequest(String.valueOf(sourceId), storageKey))
                    .retrieve()
                    .toBodilessEntity();

            // 202 외의 응답은 접수로 인정하지 않는다.
            if (!response.getStatusCode().isSameCodeAs(HttpStatus.ACCEPTED)) {
                log.warn("색인 요청 실패: AI 서버가 접수하지 않음. sourceId={}, attemptId={}, status={}",
                        sourceId, attemptId, response.getStatusCode().value());
                throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
            }
        } catch (RestClientResponseException exception) {
            int status = exception.getStatusCode().value();
            log.warn("색인 요청 실패: AI 서버 오류 응답. sourceId={}, attemptId={}, status={}",
                    sourceId, attemptId, status);
            throw new BusinessException(toErrorCode(status));
        } catch (RestClientException exception) {
            log.warn("색인 요청 실패: AI 서버 연결 실패 또는 시간 초과. sourceId={}, attemptId={}, cause={}",
                    sourceId, attemptId, exception.getMostSpecificCause().getClass().getSimpleName());
            // 연결 실패·시간 초과만 재시도 대상으로 분류한다.
            throw new BusinessException(exception.contains(IOException.class)
                    ? ErrorCode.AI_SERVICE_UNAVAILABLE : ErrorCode.INTERNAL_SERVER_ERROR);
        }
    }

    // 400·401·403은 서버 간 호출 문제이므로 서버 오류로 처리한다.
    private static ErrorCode toErrorCode(int status) {
        return switch (status) {
            case 404 -> ErrorCode.DOCUMENT_NOT_FOUND;
            case 422 -> ErrorCode.AI_INPUT_UNPROCESSABLE;
            // 502·504는 AI 서버 앞의 프록시가 보내는 일시적 장애
            case 502, 503, 504 -> ErrorCode.AI_SERVICE_UNAVAILABLE;
            default -> ErrorCode.INTERNAL_SERVER_ERROR;
        };
    }

    // AI 서버 요청 본문. fileRef는 공유 폴더 안의 파일 이름이다.
    private record IndexingRequest(String documentId, String fileRef) {
    }
}
