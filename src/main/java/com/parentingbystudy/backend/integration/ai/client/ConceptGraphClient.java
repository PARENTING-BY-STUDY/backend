package com.parentingbystudy.backend.integration.ai.client;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.integration.ai.dto.ConceptGraphResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.io.IOException;
import java.time.Duration;

// 개념 그래프 조회 및 삭제 (AI-API-009, DOC-API-002)
@Slf4j
@Component
public class ConceptGraphClient {

    // AI 서버에 요청을 보내는 도구
    private final RestClient client;
    // AI 서버와 공유하는 서비스 토큰
    private final String token;


    public ConceptGraphClient(@Value("${app.ai.base-url}") String baseUrl,
                              @Value("${app.ai.service-token}") String token,
                              @Value("${app.ai.connect-timeout}") Duration connectTimeout,
                              @Value("${app.ai.concept-graph-read-timeout}") Duration readTimeout) {
        // AI 서버가 멈춰도 계속 기다리지 않도록 대기 시간을 제한한다.
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeout); // 연결될 때까지
        factory.setReadTimeout(readTimeout);       // 연결된 뒤 응답이 올 때까지
        this.client = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
        this.token = token;
    }

    // sourceId는 회원 과목 ID가 아닌 공통 자료 ID다.
    public ConceptGraphResponse getConceptGraph(long sourceId) {
        ConceptGraphResponse response;
        try {
            response = client.get()
                    .uri("/internal/ai/v1/documents/{documentId}/concept-graph", sourceId)
                    .headers(headers -> headers.setBearerAuth(token))
                    .retrieve()
                    .body(ConceptGraphResponse.class);
        } catch (RestClientResponseException exception) {
            int status = exception.getStatusCode().value();
            log.warn("개념 분석 결과 조회 실패: AI 서버가 오류 응답 반환. sourceId={}, status={}", sourceId, status);
            throw new BusinessException(toErrorCode(status));
        } catch (RestClientException exception) {
            String cause = exception.getMostSpecificCause().getClass().getSimpleName();
            // 연결 실패·시간 초과만 재시도할 수 있는 장애로 본다. 응답 형식 오류는 다시 호출해도 같다.
            if (exception.contains(IOException.class)) {
                log.warn("개념 분석 결과 조회 실패: AI 서버 연결 실패 또는 시간 초과. sourceId={}, cause={}", sourceId, cause);
                throw new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE);
            }
            log.warn("개념 분석 결과 조회 실패: AI 서버 응답 형식 오류. sourceId={}, cause={}", sourceId, cause);
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }

        if (response == null) {
            log.warn("개념 분석 결과 조회 실패: AI 서버 응답 본문 없음. sourceId={}", sourceId);
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }
        return response;
    }

    // 정리 대상 자료의 그래프 삭제 (이미 없는 자료도 성공)
    public void deleteConceptGraph(long sourceId) {
        try {
            client.delete()
                    .uri("/internal/ai/v1/documents/{documentId}/concept-graph", sourceId)
                    .headers(headers -> headers.setBearerAuth(token))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException exception) {
            String cause = exception.getMostSpecificCause().getClass().getSimpleName();
            log.warn("개념 그래프 삭제 실패. sourceId={}, cause={}", sourceId, cause);
            throw new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE);
        }
    }

    // 400·401은 회원 입력이 아닌 서버 간 호출 문제이므로 서버 오류로 처리한다.
    private static ErrorCode toErrorCode(int status) {
        return switch (status) {
            case 404 -> ErrorCode.DOCUMENT_NOT_FOUND;
            // 502·504는 AI 서버 앞의 프록시가 보내는 일시적 장애
            case 502, 503, 504 -> ErrorCode.AI_SERVICE_UNAVAILABLE;
            default -> ErrorCode.INTERNAL_SERVER_ERROR;
        };
    }
}