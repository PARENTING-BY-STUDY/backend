package com.parentingbystudy.backend.relationship.controller;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.ErrorResponse.FieldError;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import com.parentingbystudy.backend.relationship.service.RunawayReturnService;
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

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/games/{gameId}/runaway")
public class RunawayReturnController {

    private final RunawayReturnService service;

    @PostMapping("/return")
    public ResponseEntity<JsonNode> completeReturn(
            @AuthenticationPrincipal MemberPrincipal member,
            @PathVariable long gameId,
            @RequestHeader(IdempotencyKey.HEADER) String key,
            @RequestBody(required = false) JsonNode body) {
        if (body != null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT,
                    List.of(new FieldError("body", "요청 본문을 보내지 마세요.")));
        }
        var result = service.completeReturn(member.memberId(), gameId, key);
        return ResponseEntity.status(result.statusCode()).body(result.body());
    }
}
