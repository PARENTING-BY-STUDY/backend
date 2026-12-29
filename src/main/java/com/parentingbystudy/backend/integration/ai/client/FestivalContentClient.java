package com.parentingbystudy.backend.integration.ai.client;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.integration.ai.dto.FestivalContentRequest;
import com.parentingbystudy.backend.integration.ai.dto.FestivalContentResponse;
import java.io.IOException;
import java.time.Duration;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

// 수확제 콘텐츠 생성 요청 (AI-API-004)
@Slf4j
@Component
public class FestivalContentClient {

    private final RestClient client;
    private final String token;

    public FestivalContentClient(
            @Value("${app.ai.base-url}") String baseUrl,
            @Value("${app.ai.service-token}") String token,
            @Value("${app.ai.connect-timeout}") Duration connectTimeout,
            @Value("${app.festival-content.read-timeout}") Duration readTimeout
    ) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeout);
        factory.setReadTimeout(readTimeout);
        this.client = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
        this.token = token;
    }

    // 생성이 끝날 때까지 기다려 결과를 받는다. 재시도 횟수는 생성 상태와 함께 DB에서 관리하므로 여기서는 한 번만 호출한다.
    public FestivalContentResponse generate(FestivalContentRequest request) {
        try {
            FestivalContentResponse response = client.post()
                    .uri("/internal/ai/v1/festival-content-generations")
                    .headers(headers -> headers.setBearerAuth(token))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(FestivalContentResponse.class);
            validateResponse(request, response);
            return response;
        } catch (RestClientResponseException exception) {
            int status = exception.getStatusCode().value();
            log.warn("수확제 콘텐츠 생성 요청 실패: AI 서버 오류 응답. gameId={}, status={}", request.gameId(), status);
            throw new BusinessException(toErrorCode(status));
        } catch (RestClientException exception) {
            log.warn("수확제 콘텐츠 생성 요청 실패: 연결 실패·시간 초과 또는 응답 형식 오류. gameId={}, cause={}",
                    request.gameId(), exception.getMostSpecificCause().getClass().getSimpleName());
            throw new BusinessException(exception.contains(IOException.class)
                    ? ErrorCode.AI_SERVICE_UNAVAILABLE : ErrorCode.INTERNAL_SERVER_ERROR);
        }
    }

    // 다른 연차나 종목의 결과가 저장되는 것을 막는다.
    private static void validateResponse(FestivalContentRequest request, FestivalContentResponse response) {
        if (response == null
                || response.content() == null
                || response.year() != request.year()
                || !request.eventType().equals(response.eventType())) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }
    }

    // 재시도 여부를 구분할 수 있도록 AI 서버 HTTP 상태를 명세 오류 코드로 변환한다. (AI-API-004, DOC-009)
    private static ErrorCode toErrorCode(int status) {
        return switch (status) {
            case 400 -> ErrorCode.INVALID_INPUT;
            case 401 -> ErrorCode.SERVICE_AUTH_FAILED;
            case 403 -> ErrorCode.ACCESS_DENIED;
            case 404 -> ErrorCode.DOCUMENT_NOT_FOUND;
            case 422 -> ErrorCode.AI_INPUT_UNPROCESSABLE;
            case 408, 429, 502, 503, 504 -> ErrorCode.AI_SERVICE_UNAVAILABLE;
            default -> ErrorCode.INTERNAL_SERVER_ERROR;
        };
    }
}
