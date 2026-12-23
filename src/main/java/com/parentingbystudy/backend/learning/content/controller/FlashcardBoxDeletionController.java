package com.parentingbystudy.backend.learning.content.controller;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import com.parentingbystudy.backend.learning.content.service.FlashcardBoxDeletionService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

// 보관 플래시카드 삭제 (DOC-API-006)
@RestController
@RequiredArgsConstructor
public class FlashcardBoxDeletionController {

    private final FlashcardBoxDeletionService service;

    @DeleteMapping("/v1/flashcard-box/cards/{cardId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteSavedCard(@AuthenticationPrincipal MemberPrincipal member, @PathVariable long cardId,
                                @RequestHeader(name = IdempotencyKey.HEADER, required = false) String key) {
        // 로그인 정보가 없으면 401
        if (member == null) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED);
        }
        service.deleteSavedCard(member.memberId(), cardId, key);
    }
}
