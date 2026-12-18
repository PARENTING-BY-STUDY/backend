package com.parentingbystudy.backend.global.error;

import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Objects;

@Getter
public class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;
    private final List<ErrorResponse.FieldError> fieldErrors;

    public BusinessException(ErrorCode errorCode) {
        this(errorCode, null, null);
    }

    public BusinessException(ErrorCode errorCode, List<ErrorResponse.FieldError> fieldErrors) {
        this(errorCode, null, fieldErrors);
    }

    public BusinessException(ErrorCode errorCode, String message, List<ErrorResponse.FieldError> fieldErrors) {
        super(message == null || message.isBlank() ? Objects.requireNonNull(errorCode).getMessage() : message);
        this.errorCode = Objects.requireNonNull(errorCode);
        this.fieldErrors = errorCode.getStatus() == HttpStatus.BAD_REQUEST
                ? List.copyOf(Objects.requireNonNullElse(fieldErrors, List.of()))
                : null;
    }
}
