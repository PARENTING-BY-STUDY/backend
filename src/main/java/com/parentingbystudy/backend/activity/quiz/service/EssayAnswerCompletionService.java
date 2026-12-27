package com.parentingbystudy.backend.activity.quiz.service;

import com.parentingbystudy.backend.activity.quiz.dto.request.EssayAnswerRequest;
import com.parentingbystudy.backend.activity.quiz.dto.response.EssayAnswerResponse;
import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

@Service
@RequiredArgsConstructor
public class EssayAnswerCompletionService {

    private final EssayAnswerService essayAnswerService;
    private final EssayAnswerResultService resultService;
    private final QuizFinishService quizFinishService;
    private final IdempotencyService idempotencyService;
    private final DaughterService daughterService;

    // AI 응답을 기다리는 동안 DB 트랜잭션을 열지 않는다. (ACT-API-005)
    @Transactional(propagation = Propagation.NEVER)
    public IdempotencyResult<JsonNode> submitAnswer(
            long memberId, long gameId, long attemptId, long questionId,
            String key, EssayAnswerRequest request) {

        var submission = essayAnswerService.submitAnswer(
                memberId, gameId, attemptId, questionId, key, request);

        if (submission instanceof EssayAnswerService.ReplayedAnswer replayed) {
            return replayed.response();
        }

        var graded = (EssayAnswerService.GradedAnswer) submission;
        String operation = EssayAnswerService.operation(gameId, attemptId, questionId);

        // 접수 시 소유권을 검증했고, apply에서 잠금 후 최초 제출 정보를 다시 확인한다.
        // 문항 반영부터 성공 응답 저장까지 공통 멱등성 서비스의 트랜잭션에 참여한다.
        return idempotencyService.execute(
                memberId, key, true, operation, gameId, request.answer(),
                () -> {},
                () -> {
                    var applied = resultService.apply(
                            memberId, gameId, attemptId, questionId,
                            graded.requestId(), request.answer(), graded.grade());
                    quizFinishService.finishEssay(memberId, gameId, applied);

                    // 기본 성장까지 반영한 최종 수치를 저장해 동일 요청에 재사용한다.
                    var stats = daughterService.getStatsForUpdate(memberId, gameId);
                    var response = new EssayAnswerResponse(
                            Long.toString(questionId), applied.correct(), applied.stressDelta(),
                            false, new EssayAnswerResponse.Stats(
                                    stats.affection(), stats.knowledge(), stats.logic(),
                                    stats.agility(), stats.sensitivity(), stats.stress()),
                            true, null, applied.correct() == null ? "UNGRADABLE" : null
                    );
                    return new IdempotencyResult<>(200, response);
                }
        );
    }
}
