package com.parentingbystudy.backend.festival.core.service;

import java.util.List;
import lombok.Getter;

@Getter
public class FestivalApiException extends RuntimeException {

    private final FestivalErrorCode errorCode;
    private final List<FieldErrorDetail> fieldErrors;

    public FestivalApiException(FestivalErrorCode errorCode) {
        this(errorCode, List.of());
    }

    public FestivalApiException(FestivalErrorCode errorCode, List<FieldErrorDetail> fieldErrors) {
        super(errorCode.getMessage());
        this.errorCode = errorCode;
        this.fieldErrors = fieldErrors == null ? List.of() : List.copyOf(fieldErrors);
    }

    public record FieldErrorDetail(String field, String reason) {
    }
}
