package com.parentingbystudy.backend.debug.controller;

import com.parentingbystudy.backend.debug.dto.request.DebugJudgmentRequest;
import com.parentingbystudy.backend.debug.service.DebugJudgmentService;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import jakarta.validation.Valid;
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

// 디버그 가출·엔딩 판정 (DBG-API-003)
@RestController
@RequestMapping("/v1/debug/games/{gameId}")
@RequiredArgsConstructor
public class DebugJudgmentController {

    private final DebugJudgmentService service;

    // 가출 또는 엔딩 판정 (개발 환경의 관리자만 가능)
    @PostMapping("/judgments")
    public ResponseEntity<JsonNode> judge(
            @AuthenticationPrincipal MemberPrincipal member,
            @PathVariable long gameId,
            @RequestHeader(IdempotencyKey.HEADER) String key,
            @Valid @RequestBody DebugJudgmentRequest request) {
        IdempotencyResult<JsonNode> result = service.judge(member.memberId(), gameId, key, request);
        return ResponseEntity.status(result.statusCode()).body(result.body());
    }
}