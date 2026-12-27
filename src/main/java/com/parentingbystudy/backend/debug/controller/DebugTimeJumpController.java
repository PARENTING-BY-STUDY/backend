package com.parentingbystudy.backend.debug.controller;

import com.parentingbystudy.backend.debug.dto.request.DebugTimeJumpRequest;
import com.parentingbystudy.backend.debug.service.DebugTimeJumpService;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.GlobalExceptionHandler.ValidationCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/v1/debug/games/{gameId}")
@RequiredArgsConstructor
public class DebugTimeJumpController {

    private final DebugTimeJumpService service;

    @PostMapping("/time-jumps")
    @ValidationCode(ErrorCode.DEBUG_VALUE_OUT_OF_RANGE)
    public ResponseEntity<JsonNode> jump(
            @AuthenticationPrincipal MemberPrincipal member,
            @PathVariable long gameId,
            @RequestHeader(IdempotencyKey.HEADER) String key,
            @RequestBody JsonNode body) {
        IdempotencyResult<JsonNode> result = service.jump(member.memberId(), gameId, key,
                DebugTimeJumpRequest.fromJson(body));
        return ResponseEntity.status(result.statusCode()).body(result.body());
    }
}
