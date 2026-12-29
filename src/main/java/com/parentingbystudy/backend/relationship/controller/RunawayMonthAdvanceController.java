package com.parentingbystudy.backend.relationship.controller;

import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import com.parentingbystudy.backend.relationship.dto.request.RunawayMonthAdvanceRequest;
import com.parentingbystudy.backend.relationship.dto.response.RunawayMonthAdvanceResponse.GameMonth;
import com.parentingbystudy.backend.relationship.service.RunawayMonthAdvanceService;
import com.parentingbystudy.backend.relationship.service.RunawayMonthMismatchException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/games/{gameId}/runaway")
public class
RunawayMonthAdvanceController {

    private final RunawayMonthAdvanceService service;

    @PostMapping("/month-advances")
    public ResponseEntity<JsonNode> advance(
            @AuthenticationPrincipal MemberPrincipal member,
            @PathVariable long gameId,
            @RequestHeader(value = IdempotencyKey.HEADER, required = false) String key,
            @RequestBody JsonNode body) {
        var result = service.advance(member.memberId(), gameId, key, RunawayMonthAdvanceRequest.fromJson(body));
        return ResponseEntity.status(result.statusCode()).body(result.body());
    }

    @ExceptionHandler(RunawayMonthMismatchException.class)
    public ResponseEntity<MonthMismatchResponse> handleMonthMismatch(RunawayMonthMismatchException exception) {
        var code = exception.getErrorCode();
        return ResponseEntity.status(code.getStatus()).body(new MonthMismatchResponse(
                code.getStatus().value(), code.getCode(), exception.getMessage(), exception.getCurrent()));
    }

    public record MonthMismatchResponse(int statusCode, String businessCode, String message, GameMonth current) {
    }
}
