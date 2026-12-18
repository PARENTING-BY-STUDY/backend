package com.parentingbystudy.backend.daughter.core.controller;

import com.parentingbystudy.backend.daughter.core.dto.request.DaughterCreateRequest;
import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/v1/games")
public class DaughterController {

    private final DaughterService daughterService;

    public DaughterController(DaughterService daughterService) {
        this.daughterService = daughterService;
    }

    @PostMapping
    public ResponseEntity<JsonNode> createDaughter(@AuthenticationPrincipal MemberPrincipal member,
                                                   @RequestHeader(IdempotencyKey.HEADER) String key,
                                                   @Valid @RequestBody DaughterCreateRequest request) {
        IdempotencyResult<JsonNode> result = daughterService.createDaughter(member.memberId(), key, request);
        HttpHeaders headers = new HttpHeaders();
        result.headers().forEach(headers::put);
        return ResponseEntity.status(result.statusCode()).headers(headers).body(result.body());
    }
}
