package com.parentingbystudy.backend.debug.controller;

import com.parentingbystudy.backend.debug.dto.request.DebugFestivalRunRequest;
import com.parentingbystudy.backend.debug.service.DebugFestivalRunService;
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
public class DebugFestivalRunController {

    private final DebugFestivalRunService service;

    @PostMapping("/festival-runs")
    public ResponseEntity<JsonNode> runFestival(
            @AuthenticationPrincipal MemberPrincipal member,
            @PathVariable long gameId,
            @RequestHeader(value = IdempotencyKey.HEADER, required = false) String key,
            @RequestBody(required = false) JsonNode body) {
        IdempotencyResult<JsonNode> result = service.runFestival(
                member.memberId(),
                gameId,
                key,
                DebugFestivalRunRequest.fromJson(body)
        );
        return ResponseEntity.status(result.statusCode()).body(result.body());
    }
}
