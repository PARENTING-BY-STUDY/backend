package com.parentingbystudy.backend.learning.content.controller;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import com.parentingbystudy.backend.learning.content.dto.response.ArchivedNoteDetailResponse;
import com.parentingbystudy.backend.learning.content.service.ArchivedNoteDetailService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

// 보관된 정리 노트 열람 (DOC-API-008)
@RestController
@RequiredArgsConstructor
public class ArchivedNoteDetailController {

    private final ArchivedNoteDetailService service;

    // archivedNoteId는 보관 목록(DOC-API-007)에서 받은 보관 기록 번호다.
    @GetMapping("/v1/archived-notes/{archivedNoteId}")
    public ArchivedNoteDetailResponse read(@AuthenticationPrincipal MemberPrincipal member,
                                           @PathVariable long archivedNoteId) {
        // 로그인 정보가 없으면 401
        if (member == null) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED);
        }
        return service.read(member.memberId(), archivedNoteId);
    }
}
