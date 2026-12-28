package com.parentingbystudy.backend.learning.content.controller;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import com.parentingbystudy.backend.learning.content.service.ArchivedNoteDeletionService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

// 보관된 정리 노트 삭제 (DOC-API-009)
@RestController
@RequiredArgsConstructor
public class ArchivedNoteDeletionController {

    private final ArchivedNoteDeletionService service;

    // 노트는 과목 단위로 한 권씩 삭제한다. 성공하면 본문 없이 204를 보낸다.
    // 요청 키(Idempotency-Key)는 보내지 않아도 된다. 보내면 같은 키의 재시도에도 204로 응답한다.
    @DeleteMapping("/v1/archived-notes/{archivedNoteId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteArchivedNote(@AuthenticationPrincipal MemberPrincipal member,
                                   @PathVariable long archivedNoteId,
                                   @RequestHeader(name = IdempotencyKey.HEADER, required = false) String key) {
        // 로그인 정보가 없으면 401
        if (member == null) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED);
        }
        service.deleteArchivedNote(member.memberId(), archivedNoteId, key);
    }
}
