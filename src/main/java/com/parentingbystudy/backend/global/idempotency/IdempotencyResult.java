package com.parentingbystudy.backend.global.idempotency;

import java.util.List;
import java.util.Map;

public record IdempotencyResult<T>(int statusCode, T body, Map<String, List<String>> headers) {

    public IdempotencyResult(int statusCode, T body) {
        this(statusCode, body, Map.of());
    }

    public boolean isSuccessful() {
        return statusCode >= 200 && statusCode < 300;
    }
}
