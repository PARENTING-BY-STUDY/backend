package com.parentingbystudy.backend.learning.content.controller;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import com.parentingbystudy.backend.learning.content.dto.response.FlashcardBoxResponse;
import com.parentingbystudy.backend.learning.content.service.FlashcardBoxService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

// 보관 플래시카드 조회 (DOC-API-005)
@RestController
@RequiredArgsConstructor
public class FlashcardBoxController {

    private final FlashcardBoxService service;

    @GetMapping("/v1/flashcard-box")
    public FlashcardBoxResponse getSavedCards(@AuthenticationPrincipal MemberPrincipal member) {
        // 로그인 정보가 없으면 401
        if (member == null) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED);
        }
        return service.getSavedCards(member.memberId());
    }
}
