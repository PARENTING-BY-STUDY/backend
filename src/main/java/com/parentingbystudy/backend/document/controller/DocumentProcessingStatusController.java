package com.parentingbystudy.backend.document.controller;

import com.parentingbystudy.backend.document.dto.response.DocumentProcessingStatusResponse;
import com.parentingbystudy.backend.document.service.DocumentProcessingStatusService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

// 자료 처리 상태·커리큘럼 조회 (DOC-API-017)
@RestController
@RequiredArgsConstructor
public class DocumentProcessingStatusController {

    private final DocumentProcessingStatusService service;

    @GetMapping("/v1/documents/{documentId}")
    public DocumentProcessingStatusResponse getProcessingStatus(
            @PathVariable long documentId,
            @AuthenticationPrincipal MemberPrincipal member
    ) {
        // 회원 정보 없음 → 401
        if (member == null) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED);
        }
        return service.getProcessingStatus(member.memberId(), documentId);
    }
}
