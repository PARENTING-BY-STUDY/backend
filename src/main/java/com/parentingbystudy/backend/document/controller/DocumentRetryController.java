package com.parentingbystudy.backend.document.controller;

import com.parentingbystudy.backend.document.service.DocumentRetryService;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

// 자료 처리 재시도 (DOC-API-003)
@RestController
@RequiredArgsConstructor
public class DocumentRetryController {

    private final DocumentRetryService service;

    @PostMapping("/v1/documents/{documentId}/retries")
    public ResponseEntity<JsonNode> retry(@AuthenticationPrincipal MemberPrincipal member,
                                          @RequestHeader(IdempotencyKey.HEADER) String key,
                                          @PathVariable long documentId) {
        // Service 결과를 그대로 응답
        IdempotencyResult<JsonNode> result = service.retry(member.memberId(), key, documentId);
        return ResponseEntity.status(result.statusCode()).body(result.body());
    }
}
