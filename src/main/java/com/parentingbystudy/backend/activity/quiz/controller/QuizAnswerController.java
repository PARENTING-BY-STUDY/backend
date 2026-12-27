package com.parentingbystudy.backend.activity.quiz.controller;

import com.parentingbystudy.backend.activity.quiz.dto.request.EssayAnswerRequest;
import com.parentingbystudy.backend.activity.quiz.dto.request.MultipleChoiceAnswerRequest;
import com.parentingbystudy.backend.activity.quiz.service.EssayAnswerCompletionService;
import com.parentingbystudy.backend.activity.quiz.service.MultipleChoiceAnswerService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.ErrorResponse.FieldError;
import com.parentingbystudy.backend.global.error.GlobalExceptionHandler.ValidationCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import jakarta.validation.Validator;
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
import com.parentingbystudy.backend.activity.core.entity.ActivityType;
import com.parentingbystudy.backend.activity.quiz.dto.request.TimedOxAnswerRequest;
import com.parentingbystudy.backend.activity.quiz.service.TimedOxAnswerService;

import java.util.List;
import java.time.Clock;
import java.time.Instant;

@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/games/{gameId}/quiz-attempts/{attemptId}/questions")
public class QuizAnswerController {

    private final MultipleChoiceAnswerService multipleChoiceAnswerService;
    private final Validator validator;
    private final TimedOxAnswerService timedOxAnswerService;
    private final Clock clock;
    private final EssayAnswerCompletionService essayAnswerCompletionService;

    // 같은 답안 제출 경로에서 문항 유형별 입력을 검증한다. (ACT-API-003, ACT-API-004)
    @PostMapping("/{questionId}/answers")
    @ValidationCode(ErrorCode.ANSWER_INVALID)
    public ResponseEntity<JsonNode> submitAnswer(
            @AuthenticationPrincipal MemberPrincipal member,
            @PathVariable("gameId") long gameId,
            @PathVariable("attemptId") long attemptId,
            @PathVariable("questionId") long questionId,
            @RequestHeader(IdempotencyKey.HEADER) String key,
            @RequestBody JsonNode body) {

        if (member == null) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED);
        }

        if (!body.isObject()) {
            throw new BusinessException(
                    ErrorCode.ANSWER_INVALID,
                    List.of(new FieldError("body", "요청 본문 형식을 확인해 주세요."))
            );
        }

        Instant receivedAt = clock.instant();
        long memberId = member.memberId();

        // O/X와 주관식은 answer를 공유하므로 저장된 유형을 우선한다. (ACT-API-005)
        ActivityType type = timedOxAnswerService.findAnswerActivityType(memberId, gameId, attemptId)
                .orElseGet(() -> body.has("answer") && !body.has("choiceId")
                        ? ActivityType.TIMED_OX : ActivityType.MULTIPLE_CHOICE);

        IdempotencyResult<JsonNode> result;
        if (type == ActivityType.WRITTEN_ANSWER) {
            EssayAnswerRequest request = EssayAnswerRequest.fromJson(body.get("answer"));
            validateAnswer(request);
            result = essayAnswerCompletionService.submitAnswer(
                    memberId, gameId, attemptId, questionId, key, request);
        } else if (type == ActivityType.TIMED_OX) {
            TimedOxAnswerRequest request = TimedOxAnswerRequest.fromJson(body.get("answer"));
            validateAnswer(request);
            result = timedOxAnswerService.submitAnswer(
                    memberId, gameId, attemptId, questionId, key, request, receivedAt);
        } else {
            MultipleChoiceAnswerRequest request =
                    MultipleChoiceAnswerRequest.fromJson(body.get("choiceId"));
            validateAnswer(request);
            result = multipleChoiceAnswerService.submitAnswer(
                    memberId, gameId, attemptId, questionId, key, request);
        }

        HttpHeaders headers = new HttpHeaders();
        result.headers().forEach(headers::put);

        return ResponseEntity.status(result.statusCode())
                .headers(headers)
                .body(result.body());
    }

    // 유형별 DTO의 검증 메시지를 표준 답안 입력 오류로 반환한다. (AUTH-API-008, ACT-API-004)
    private void validateAnswer(Object request) {
        List<FieldError> errors = validator.validate(request).stream()
                .map(violation -> new FieldError(
                        violation.getPropertyPath().toString(),
                        violation.getMessage()))
                .toList();

        if (!errors.isEmpty()) {
            throw new BusinessException(ErrorCode.ANSWER_INVALID, errors);
        }
    }
}