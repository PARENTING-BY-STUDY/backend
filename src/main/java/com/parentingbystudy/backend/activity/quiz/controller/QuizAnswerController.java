package com.parentingbystudy.backend.activity.quiz.controller;

import com.parentingbystudy.backend.activity.quiz.dto.request.MultipleChoiceAnswerRequest;
import com.parentingbystudy.backend.activity.quiz.service.MultipleChoiceAnswerService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.GlobalExceptionHandler.ValidationCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/games/{gameId}/quiz-attempts/{attemptId}/questions")
public class QuizAnswerController {

    private final MultipleChoiceAnswerService multipleChoiceAnswerService;

    // 퀴즈 답안 제출 시 인증된 회원, 필수 요청 키 및 답안 입력 형식을 검증한다. (ACT-API-004)
    @PostMapping("/{questionId}/answers")
    @ValidationCode(ErrorCode.ANSWER_INVALID)
    public ResponseEntity<JsonNode> submitAnswer(
            @AuthenticationPrincipal MemberPrincipal member,
            @PathVariable("gameId") long gameId,
            @PathVariable("attemptId") long attemptId,
            @PathVariable("questionId") long questionId,
            @RequestHeader(IdempotencyKey.HEADER) String key,
            @Valid @RequestBody MultipleChoiceAnswerRequest request) {

        if (member == null) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED);
        }

        IdempotencyResult<JsonNode> result =
                multipleChoiceAnswerService.submitAnswer(
                        member.memberId(),
                        gameId,
                        attemptId,
                        questionId,
                        key,
                        request
                );

        HttpHeaders headers = new HttpHeaders();
        result.headers().forEach(headers::put);

        return ResponseEntity.status(result.statusCode())
                .headers(headers)
                .body(result.body());
    }
}