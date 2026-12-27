package com.parentingbystudy.backend.integration.ai.client;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.integration.ai.dto.EssayGradingRequest;
import com.parentingbystudy.backend.integration.ai.dto.EssayGradingResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;

@Component
public class EssayGradingClient {

    private final RestClient client;
    private final String token;
    private final int maxRetries;

    public EssayGradingClient(
            @Value("${app.ai.base-url}") String baseUrl,
            @Value("${app.ai.service-token}") String token,
            @Value("${app.ai.connect-timeout}") Duration connectTimeout,
            @Value("${app.ai.read-timeout}") Duration readTimeout,
            @Value("${app.ai.max-retries}") int maxRetries) {

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeout);
        factory.setReadTimeout(readTimeout);
        this.client = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
        this.token = token;
        this.maxRetries = maxRetries;
    }

    // 최초 호출 이후 503 응답에만 설정된 횟수만큼 재시도한다. (AI-API-007)
    public EssayGradingResponse grade(EssayGradingRequest request) {
        for (int retries = 0; ; retries++) {
            try {
                EssayGradingResponse response = client.post()
                        .uri("/internal/ai/v1/subjective-gradings")
                        .headers(headers -> headers.setBearerAuth(token))
                        .body(request)
                        .retrieve()
                        .body(EssayGradingResponse.class);

                validateResponse(request, response);
                return response;
            } catch (RestClientResponseException exception) {
                int status = exception.getStatusCode().value();

                // 판정 불가는 답안 처리 서비스에서 보상·페널티 없이 종료한다.
                if (status == 422) {
                    throw new BusinessException(ErrorCode.AI_INPUT_UNPROCESSABLE);
                }
                if (status != 503) {
                    throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
                }
                if (retries >= maxRetries) {
                    throw new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE);
                }
            } catch (ResourceAccessException exception) {
                throw new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE);
            } catch (RestClientException exception) {
                throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
            }
        }
    }

    // 다른 문항의 결과나 필수 값이 누락된 응답이 채점에 반영되는 것을 막는다.
    private void validateResponse(EssayGradingRequest request, EssayGradingResponse response) {
        if (response == null
                || response.questionId() == null
                || !response.questionId().equals(request.questionId())
                || response.correct() == null
                || response.reason() == null
                || response.reason().isBlank()) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }
    }
}