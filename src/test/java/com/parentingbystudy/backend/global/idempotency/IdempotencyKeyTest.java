package com.parentingbystudy.backend.global.idempotency;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class IdempotencyKeyTest {

    @Test
    void requiresHeaderOnlyWhenSpecified() {
        assertThat(IdempotencyKey.parse(null, false)).isNull();
        assertThatThrownBy(() -> IdempotencyKey.parse(null, true))
                .isInstanceOfSatisfying(BusinessException.class, exception -> {
                    assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
                    assertThat(exception.getFieldErrors().getFirst().field()).isEqualTo("Idempotency-Key");
                });
    }

    @Test
    void acceptsCanonicalUuid() {
        UUID key = UUID.randomUUID();
        assertThat(IdempotencyKey.parse(key.toString(), true)).isEqualTo(key);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "123", "1-1-1-1-1", " 12345678-1234-1234-1234-123456789abc"})
    void rejectsInvalidUuid(String value) {
        assertThatThrownBy(() -> IdempotencyKey.parse(value, false))
                .isInstanceOfSatisfying(BusinessException.class,
                        exception -> assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
    }
}
