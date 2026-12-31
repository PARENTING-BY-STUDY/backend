package com.parentingbystudy.backend.document.controller;

import com.parentingbystudy.backend.document.service.DocumentDeleteService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

// 과목 삭제 (DOC-API-002)
@RestController
@RequiredArgsConstructor
public class DocumentDeleteController {

    private final DocumentDeleteService service;

    @DeleteMapping("/v1/documents/{documentId}")
    public ResponseEntity<JsonNode> delete(@AuthenticationPrincipal MemberPrincipal member,
                                           @RequestHeader(name = IdempotencyKey.HEADER, required = false) String key,
                                           @PathVariable long documentId) {
        // 로그인 정보 없음 (401)
        if (member == null) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED);
        }

        IdempotencyResult<JsonNode> result = service.delete(member.memberId(), key, documentId);
        return ResponseEntity.status(result.statusCode()).body(result.body());
    }
}
