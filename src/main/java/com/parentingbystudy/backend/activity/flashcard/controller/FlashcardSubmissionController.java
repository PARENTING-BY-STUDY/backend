package com.parentingbystudy.backend.activity.flashcard.controller;

import com.parentingbystudy.backend.activity.flashcard.dto.request.FlashcardSubmissionRequest;
import com.parentingbystudy.backend.activity.flashcard.service.FlashcardSubmissionService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

// 플래시카드 완료(통과·보관) 제출 (ACT-API-001)
@RestController
@RequiredArgsConstructor
public class FlashcardSubmissionController {

    private final FlashcardSubmissionService service;

    @PostMapping("/v1/games/{gameId}/activity-slots/{slotId}/flashcards/submissions")
    public ResponseEntity<JsonNode> submit(@AuthenticationPrincipal MemberPrincipal member,
                                           @PathVariable long gameId, @PathVariable long slotId,
                                           @RequestHeader(IdempotencyKey.HEADER) String key,
                                           @Valid @RequestBody FlashcardSubmissionRequest request) {
        // 로그인 정보가 없으면 401
        if (member == null) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED);
        }
        // 서비스가 정한 상태 코드와 본문을 그대로 응답한다. 재시도면 처음 성공 응답이 나간다.
        IdempotencyResult<JsonNode> result = service.submit(member.memberId(), gameId, slotId, key, request);
        return ResponseEntity.status(result.statusCode()).body(result.body());
    }
}
