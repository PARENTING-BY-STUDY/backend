package com.parentingbystudy.backend.activity.care.controller;

import com.parentingbystudy.backend.activity.care.service.RestCompletionService;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/games/{gameId}/activity-slots/{slotId}")
public class RestCompletionController {

    private final RestCompletionService restCompletionService;

    @PostMapping("/rest-completions")
    public ResponseEntity<JsonNode> completeRest(
            @AuthenticationPrincipal MemberPrincipal member,
            @PathVariable long gameId,
            @PathVariable long slotId,
            @RequestHeader(IdempotencyKey.HEADER) String key) {

        IdempotencyResult<JsonNode> result =
                restCompletionService.completeRest(
                        member.memberId(), gameId, slotId, key
                );

        HttpHeaders headers = new HttpHeaders();
        result.headers().forEach(headers::put);

        return ResponseEntity.status(result.statusCode())
                .headers(headers)
                .body(result.body());
    }
}
