package com.parentingbystudy.backend.festival.core.controller;

import com.parentingbystudy.backend.festival.core.dto.response.FestivalErrorResponse;
import com.parentingbystudy.backend.festival.core.service.FestivalApiException;
import com.parentingbystudy.backend.festival.core.service.FestivalApiException.FieldErrorDetail;
import com.parentingbystudy.backend.festival.core.service.FestivalErrorCode;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

// global/error(AUTH-API-008) 머지 전까지 수확제 컨트롤러에 한정해 표준 오류 형식을 적용
@RestControllerAdvice(basePackageClasses = FestivalEventController.class)
public class FestivalCoreExceptionHandler {

    @ExceptionHandler(FestivalApiException.class)
    public ResponseEntity<FestivalErrorResponse> handleFestivalApiException(FestivalApiException ex) {
        FestivalErrorCode code = ex.getErrorCode();
        FestivalErrorResponse body = new FestivalErrorResponse(
                code.getStatus().value(),
                code.getCode(),
                code.getMessage(),
                ex.getFieldErrors()
        );
        return ResponseEntity.status(code.getStatus()).body(body);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<FestivalErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        FestivalErrorCode code = FestivalErrorCode.INVALID_INPUT;
        String field = ex.getName();
        FestivalErrorResponse body = new FestivalErrorResponse(
                code.getStatus().value(),
                code.getCode(),
                code.getMessage(),
                List.of(new FieldErrorDetail(field, "올바른 정수 형식이어야 합니다."))
        );
        return ResponseEntity.status(code.getStatus()).body(body);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<FestivalErrorResponse> handleUnexpectedException(Exception ex) {
        FestivalErrorCode code = FestivalErrorCode.INTERNAL_SERVER_ERROR;
        FestivalErrorResponse body = new FestivalErrorResponse(
                code.getStatus().value(),
                code.getCode(),
                code.getMessage(),
                List.of()
        );
        return ResponseEntity.status(code.getStatus()).body(body);
    }
}
