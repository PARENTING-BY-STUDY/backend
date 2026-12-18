package com.parentingbystudy.backend.global.error;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Objects;

public record ErrorResponse(
        int statusCode,
        String businessCode,
        String message,
        @JsonInclude(JsonInclude.Include.NON_NULL) List<FieldError> fieldErrors
) {
    public ErrorResponse {
        fieldErrors = statusCode == HttpStatus.BAD_REQUEST.value()
                ? List.copyOf(Objects.requireNonNullElse(fieldErrors, List.of()))
                : null;
    }

    public static ErrorResponse of(ErrorCode errorCode) {
        return of(errorCode, null, null);
    }

    public static ErrorResponse of(ErrorCode errorCode, List<FieldError> fieldErrors) {
        return of(errorCode, null, fieldErrors);
    }

    public static ErrorResponse of(ErrorCode errorCode, String message, List<FieldError> fieldErrors) {
        String responseMessage = switch (errorCode) {
            case INTERNAL_SERVER_ERROR, INVALID_CREDENTIALS -> errorCode.getMessage();
            default -> message == null || message.isBlank() ? errorCode.getMessage() : message;
        };

        return new ErrorResponse(errorCode.getStatus().value(), errorCode.getCode(),
                responseMessage, fieldErrors);
    }

    public record FieldError(String field, String reason) {
    }
}
