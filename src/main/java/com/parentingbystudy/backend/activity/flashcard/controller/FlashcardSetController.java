package com.parentingbystudy.backend.activity.flashcard.controller;

import com.parentingbystudy.backend.activity.flashcard.dto.response.FlashcardSetResponse;
import com.parentingbystudy.backend.activity.flashcard.service.FlashcardSetService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

// 플래시카드 세트 조회 (ACT-API-014)
@RestController
@RequiredArgsConstructor
public class FlashcardSetController {

    private final FlashcardSetService service;

    @GetMapping("/v1/games/{gameId}/activity-slots/{slotId}/flashcards")
    public FlashcardSetResponse getFlashcards(@AuthenticationPrincipal MemberPrincipal member,
                                              @PathVariable long gameId, @PathVariable long slotId) {
        // 로그인 정보가 없으면 401
        if (member == null) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED);
        }
        return service.getFlashcards(member.memberId(), gameId, slotId);
    }
}
