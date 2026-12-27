package com.parentingbystudy.backend.activity.quiz.service;

import com.parentingbystudy.backend.activity.quiz.dto.request.EssayAnswerRequest;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import com.parentingbystudy.backend.integration.ai.client.EssayGradingClient;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class EssayAnswerService {

    private final EssayGradingClient gradingClient;
    private final EssayAnswerPreparationService preparationService;
    private final IdempotencyService idempotencyService;

    // 완료된 동일 요청은 저장된 응답을 반환하고 새 제출만 채점한다. (ACT-API-005)
    // AI 응답을 기다리는 동안 DB 잠금을 유지하지 않도록 외부 트랜잭션을 차단한다.
    @Transactional(propagation = Propagation.NEVER)
    public SubmissionResult submitAnswer(
            long memberId, long gameId, long attemptId, long questionId,
            String key, EssayAnswerRequest request) {

        UUID requestId = IdempotencyKey.parse(key, true);
        String operation = "POST /v1/games/%d/quiz-attempts/%d/questions/%d/answers"
                .formatted(gameId, attemptId, questionId);

        // 완료된 키라도 답안이 달라지면 공통 멱등성 서비스가 409로 거절한다.
        if (idempotencyService.hasCompletedRequest(memberId, requestId, operation)) {
            var saved = idempotencyService.execute(
                    memberId, key, true, operation, gameId, request.answer(),
                    () -> {
                        throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
                    },
                    () -> {
                        throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
                    }
            );
            return new ReplayedAnswer(saved);
        }

        // 접수 트랜잭션에서 문항을 잠그고 최초 답안 저장 또는 재채점 전환을 마친다.
        var prepared = preparationService.prepare(
                memberId, gameId, attemptId, questionId, key, request);

        // 접수 트랜잭션이 커밋된 뒤 AI를 호출한다. (ACT-API-005)
        Grade grade;
        try {
            grade = gradeAnswer(prepared);
        } catch (BusinessException exception) {
            // 자동 재시도를 소진한 경우 문항을 재시도 대기로 복구한 뒤 503을 전달한다.
            // 422 판정 불가는 gradeAnswer()에서 UNGRADABLE로 처리한다.
            if (exception.getErrorCode() == ErrorCode.AI_SERVICE_UNAVAILABLE) {
                preparationService.markRetryPending(
                        memberId, gameId, attemptId, questionId, requestId, request.answer());
            }
            throw exception;
        }

        return new GradedAnswer(requestId, grade);
    }

    // 제출 접수 트랜잭션이 끝난 뒤 준비된 요청으로 AI를 호출한다. (ACT-API-005)
    public Grade gradeAnswer(EssayAnswerPreparationService.PreparedAnswer prepared) {
        var gradingRequest = prepared.gradingRequest();
        List<String> matchedKeywords = prepared.matchedKeywords();

        // 빈 답안과 공백만 있는 답안은 접수 단계에서 AI 요청을 생략한다.
        if (gradingRequest == null) {
            return new Grade(GradingStatus.INCORRECT, "빈 답안", List.of());
        }

        try {
            var response = gradingClient.grade(gradingRequest);
            GradingStatus status = response.correct()
                    ? GradingStatus.CORRECT
                    : GradingStatus.INCORRECT;

            return new Grade(status, response.reason(), matchedKeywords);
        } catch (BusinessException exception) {
            // 판정 불가는 보상·페널티 없이 종료할 수 있도록 오답과 구분한다. (AI-API-007)
            if (exception.getErrorCode() == ErrorCode.AI_INPUT_UNPROCESSABLE) {
                return new Grade(GradingStatus.UNGRADABLE, "AI 판정 불가", matchedKeywords);
            }

            // 일시 장애 등은 호출한 쪽에서 답안을 보존하고 재개할 수 있도록 전달한다.
            throw exception;
        }
    }

    // 저장된 최종 응답과 이번에 새로 채점한 결과를 구분한다.
    public sealed interface SubmissionResult permits ReplayedAnswer, GradedAnswer {
    }

    // 완료된 요청은 이전 HTTP 상태 코드와 응답 본문을 그대로 사용한다.
    public record ReplayedAnswer(IdempotencyResult<JsonNode> response)
            implements SubmissionResult {
    }

    // 새 채점 결과는 이후 결과 저장 트랜잭션에서 문항과 보상에 반영한다.
    public record GradedAnswer(UUID requestId, Grade grade)
            implements SubmissionResult {
    }

    public enum GradingStatus {
        CORRECT,
        INCORRECT,
        UNGRADABLE
    }

    // 최종 판정과 채점 근거, 답안에서 일치한 핵심어를 함께 반환한다.
    public record Grade(GradingStatus status, String reason, List<String> matchedKeywords) {
    }
}