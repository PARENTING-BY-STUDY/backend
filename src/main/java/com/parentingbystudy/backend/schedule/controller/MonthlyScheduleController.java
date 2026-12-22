package com.parentingbystudy.backend.schedule.controller;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.GlobalExceptionHandler.ValidationCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import com.parentingbystudy.backend.schedule.dto.request.MonthlyScheduleRequest;
import com.parentingbystudy.backend.schedule.service.MonthlyScheduleService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@RestController
@RequiredArgsConstructor
public class MonthlyScheduleController {

    private final MonthlyScheduleService monthlyScheduleService;

    @PutMapping("/v1/games/{gameId}/years/{year}/months/{month}/schedule")
    @ValidationCode(ErrorCode.SCHEDULE_INPUT_INVALID)
    public ResponseEntity<JsonNode> saveSchedule(
            @AuthenticationPrincipal MemberPrincipal member,
            @PathVariable("gameId") long gameId,
            @PathVariable("year") int year,
            @PathVariable("month") int month,
            @RequestHeader(value = IdempotencyKey.HEADER, required = false) String key,
            @Valid @RequestBody MonthlyScheduleRequest request) {

        if (member == null) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED);
        }

        IdempotencyResult<JsonNode> result = monthlyScheduleService.saveSchedule(
                member.memberId(), gameId, year, month, key, request);

        HttpHeaders headers = new HttpHeaders();
        result.headers().forEach(headers::put);

        return ResponseEntity.status(result.statusCode())
                .headers(headers)
                .body(result.body());
    }
}