package com.parentingbystudy.backend.document.controller;

import com.parentingbystudy.backend.document.dto.response.DocumentListResponse;
import com.parentingbystudy.backend.document.service.DocumentListService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

// 과목 목록 조회 (DOC-API-001)
@RestController
@RequiredArgsConstructor
public class DocumentListController {

    private final DocumentListService service;

    @GetMapping("/v1/documents")
    public DocumentListResponse getDocuments(@AuthenticationPrincipal MemberPrincipal member) {
        // 회원 정보 없음 → 401
        if (member == null) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED);
        }
        return service.getDocuments(member.memberId());
    }
}
