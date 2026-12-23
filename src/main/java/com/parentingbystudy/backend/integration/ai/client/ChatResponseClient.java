package com.parentingbystudy.backend.integration.ai.client;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.ErrorResponse.FieldError;
import com.parentingbystudy.backend.integration.ai.dto.ChatResponseRequest;
import com.parentingbystudy.backend.relationship.dto.response.ChatMessageResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import java.time.Duration;
import java.util.List;

@Component
public class ChatResponseClient {
    private final RestClient client;
    private final String token;

    public ChatResponseClient(@Value("${app.ai.base-url}") String baseUrl,
                              @Value("${app.ai.service-token}") String token,
                              @Value("${app.ai.connect-timeout}") Duration connectTimeout,
                              @Value("${app.ai.read-timeout}") Duration readTimeout) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeout);
        factory.setReadTimeout(readTimeout);
        this.client = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
        this.token = token;
    }

    public ChatMessageResponse generate(ChatResponseRequest request) {
        try {
            return client.post().uri("/internal/ai/v1/chat-responses")
                    .headers(headers -> headers.setBearerAuth(token))
                    .body(request).retrieve().body(ChatMessageResponse.class);
        } catch (ResourceAccessException exception) {
            throw new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE);
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().value() == 503) {
                throw new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE);
            }
            if (exception.getStatusCode().value() == 422) {
                throw new BusinessException(ErrorCode.CHAT_MESSAGE_INVALID,
                        List.of(new FieldError("message", "질문 내용을 확인해 주세요.")));
            }
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }
    }
}
