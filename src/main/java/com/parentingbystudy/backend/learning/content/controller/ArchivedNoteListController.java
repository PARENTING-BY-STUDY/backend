package com.parentingbystudy.backend.learning.content.controller;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import com.parentingbystudy.backend.learning.content.dto.response.ArchivedNoteListResponse;
import com.parentingbystudy.backend.learning.content.service.ArchivedNoteListService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

// 보관된 정리 노트 목록 조회 (DOC-API-007)
@RestController
@RequiredArgsConstructor
public class ArchivedNoteListController {

    private final ArchivedNoteListService service;

    @GetMapping("/v1/archived-notes")
    public ArchivedNoteListResponse getArchivedNotes(@AuthenticationPrincipal MemberPrincipal member) {
        // 로그인 정보가 없으면 401
        if (member == null) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED);
        }
        // 회원 번호는 요청에서 받지 않고 로그인 정보에서 꺼낸다. 그래서 다른 회원의 목록을 요청할 방법이 없다.
        return service.getArchivedNotes(member.memberId());
    }
}
