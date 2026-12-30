package com.parentingbystudy.backend.subscription.controller;

import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import com.parentingbystudy.backend.subscription.dto.request.SubscriptionCreateRequest;
import com.parentingbystudy.backend.subscription.service.SubscriptionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

// 구독 신청 (SUB-API-003)
@RestController
@RequestMapping("/v1/subscriptions")
@RequiredArgsConstructor
public class SubscriptionController {

    private final SubscriptionService subscriptionService;

    @PostMapping
    public ResponseEntity<JsonNode> subscribe(@AuthenticationPrincipal MemberPrincipal member,
                                              @RequestHeader(IdempotencyKey.HEADER) String key,
                                              @Valid @RequestBody SubscriptionCreateRequest request) {
        IdempotencyResult<JsonNode> result = subscriptionService.subscribe(member.memberId(), key, request);
        return ResponseEntity.status(result.statusCode()).body(result.body());
    }
}
