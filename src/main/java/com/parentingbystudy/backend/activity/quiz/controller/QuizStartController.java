package com.parentingbystudy.backend.activity.quiz.controller;

import com.parentingbystudy.backend.activity.quiz.service.QuizStartService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/games/{gameId}/activity-slots/{slotId}")
public class QuizStartController {

    private final QuizStartService quizStartService;

    // 채점형 퀴즈 시작 요청을 처리한다. (ACT-API-002)
    @PostMapping("/quiz-attempts")
    public ResponseEntity<JsonNode> startQuiz(
            @AuthenticationPrincipal MemberPrincipal member,
            @PathVariable("gameId") long gameId,
            @PathVariable("slotId") long slotId,
            @RequestHeader(IdempotencyKey.HEADER) String key) {

        if (member == null) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED);
        }

        IdempotencyResult<JsonNode> result =
                quizStartService.startQuiz(
                        member.memberId(),
                        gameId,
                        slotId,
                        key
                );

        HttpHeaders headers = new HttpHeaders();
        result.headers().forEach(headers::put);

        return ResponseEntity.status(result.statusCode())
                .headers(headers)
                .body(result.body());
    }
}
