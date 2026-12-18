package com.parentingbystudy.backend.global.idempotency;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

@Service
public class IdempotencyService {

    private final IdempotencyRepository repository;
    private final ObjectMapper mapper;
    private final Clock clock;

    public IdempotencyService(IdempotencyRepository repository, ObjectMapper mapper, Clock clock) {
        this.repository = repository;
        this.mapper = mapper;
        this.clock = clock;
    }

    /**
     * 새 요청에서만 업무 규칙과 소유권을 검사하고 업무 변경 및 성공 응답을 한 트랜잭션에서 저장한다.
     * operation은 HTTP 메서드와 실제 URI(예: POST /v1/games/1/resets)를 사용한다.
     * 요청 입력에는 대상 ID, 검증을 마친 본문 등 효과를 결정하는 모든 값을 포함한다.
     * Controller는 결과의 상태 코드, 본문 및 헤더를 HTTP 응답으로 변환한다.
     */
    @Transactional
    public IdempotencyResult<JsonNode> execute(long memberId, String header, boolean required, String operation,
                                               Object target, Object normalizedInput,
                                               Runnable authorize, Supplier<IdempotencyResult<?>> action) {
        UUID key = IdempotencyKey.parse(header, required);
        if (key == null) {
            authorize.run();
            return executeAction(action);
        }

        String fingerprint = fingerprint(operation, target, normalizedInput);
        if (!repository.tryLock(memberId, key)) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
        }

        var saved = repository.find(memberId, key);
        if (saved.isPresent()) {
            StoredResponse record = mapper.readValue(saved.get(), StoredResponse.class);
            if (!record.fingerprint().equals(fingerprint)) {
                throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
            }
            return new IdempotencyResult<>(record.statusCode(), record.body());
        }

        authorize.run();
        IdempotencyResult<JsonNode> response = executeAction(action);
        if (response.isSuccessful()) {
            StoredResponse record = new StoredResponse(operation, fingerprint, response.statusCode(),
                    response.body(), clock.instant());
            repository.save(memberId, key, mapper.writeValueAsString(record));
        }
        return response;
    }

    @Transactional(readOnly = true)
    public boolean hasCompletedRequest(long memberId, UUID key, String operation) {
        var saved = repository.find(memberId, key);
        if (saved.isEmpty()) {
            return false;
        }

        StoredResponse record = mapper.readValue(saved.get(), StoredResponse.class);
        if (!operation.equals(record.operation())) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
        }
        return true;
    }

    private IdempotencyResult<JsonNode> executeAction(Supplier<IdempotencyResult<?>> action) {
        IdempotencyResult<?> response = action.get();
        if (!response.isSuccessful()) {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
        }
        JsonNode body = response.body() == null ? null : mapper.valueToTree(response.body());
        return new IdempotencyResult<>(response.statusCode(), body, response.headers());
    }

    private String fingerprint(String operation, Object target, Object normalizedInput) {
        ObjectNode request = mapper.createObjectNode();
        request.put("operation", operation);
        request.set("target", mapper.valueToTree(target));
        request.set("input", mapper.valueToTree(normalizedInput));
        byte[] canonical = mapper.writeValueAsString(canonicalize(request)).getBytes(StandardCharsets.UTF_8);
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(canonical));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256을 사용할 수 없습니다.", exception);
        }
    }

    private JsonNode canonicalize(JsonNode node) {
        if (node.isObject()) {
            ObjectNode result = mapper.createObjectNode();
            node.properties().stream().sorted(Map.Entry.comparingByKey())
                    .forEach(entry -> result.set(entry.getKey(), canonicalize(entry.getValue())));
            return result;
        }

        if (node.isArray()) {
            ArrayNode result = mapper.createArrayNode();
            node.forEach(element -> result.add(canonicalize(element)));
            return result;
        }
        return node;
    }

    public record StoredResponse(String operation, String fingerprint, int statusCode, JsonNode body, Instant completedAt) {
    }
}
