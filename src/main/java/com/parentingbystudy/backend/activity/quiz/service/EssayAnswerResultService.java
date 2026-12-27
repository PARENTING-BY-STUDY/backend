package com.parentingbystudy.backend.activity.quiz.service;

import com.parentingbystudy.backend.activity.core.entity.ActionSlot;
import com.parentingbystudy.backend.activity.quiz.service.EssayAnswerService.Grade;
import com.parentingbystudy.backend.daughter.core.entity.Daughter;
import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class EssayAnswerResultService {

    private static final int CORRECT_STRESS_DELTA = -15;
    private static final int INCORRECT_STRESS_DELTA = 20;
    private static final int CORRECT_SENSITIVITY_DELTA = 2;

    private final EssayAnswerValidationService validationService;
    private final DaughterService daughterService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    // 문항 저장과 퀴즈 종료가 함께 성공하거나 롤백되도록 호출자의 트랜잭션에 참여한다.
    @Transactional(propagation = Propagation.MANDATORY)
    public AppliedGrade apply(
            long memberId, long gameId, long attemptId, long questionId,
            UUID requestId, String answer, Grade grade) {

        // AI 호출 중 다른 요청이 결과를 확정했는지 문항을 다시 잠그고 확인한다.
        var target = validationService.lockGradingQuestion(
                memberId, gameId, attemptId, questionId, requestId, answer);
        var question = target.question();

        Boolean correct = switch (grade.status()) {
            case CORRECT -> Boolean.TRUE;
            case INCORRECT -> Boolean.FALSE;
            case UNGRADABLE -> null;
        };

        // 최초 요청 키와 출제 당시 기준을 유지하며 이번 채점 근거를 추가한다. (ACT-API-005)
        var basis = objectMapper.readTree(question.getGradingBasis());
        if (!(basis instanceof ObjectNode metadata)
                || !metadata.path("gradingSnapshot").isObject()) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }

        metadata.put("gradingStatus", grade.status().name());
        metadata.put("reason", grade.reason());
        metadata.set("matchedKeywords", objectMapper.valueToTree(grade.matchedKeywords()));

        short stressDelta = 0;
        short sensitivityDelta = 0;

        // 판정 불가에는 스트레스와 성장 변화를 적용하지 않는다.
        // 방어권은 ACT-012 고도화 범위이므로 MVP에서는 차감하지 않는다.
        if (correct != null) {
            int requestedStress = correct ? CORRECT_STRESS_DELTA : INCORRECT_STRESS_DELTA;
            var change = daughterService.changeStats(memberId, gameId, 0, requestedStress);

            // 스트레스 상한·하한 적용 후 실제 변화량만 기록한다.
            stressDelta = (short) change.stressDelta();

            if (correct) {
                sensitivityDelta = applySensitivity(memberId, gameId);
            }
        }

        Instant now = clock.instant();
        question.finishEssayGrading(
                correct, stressDelta, objectMapper.writeValueAsString(metadata), now);

        return new AppliedGrade(target.slot(), correct, stressDelta, sensitivityDelta, now);
    }

    // 주관식 정답의 감수성은 행동칸당 한 번 지급한다. (ACT-API-005)
    private short applySensitivity(long memberId, long gameId) {
        var before = daughterService.getStatsForUpdate(memberId, gameId);
        int next = Math.min(
                Daughter.MAX_GROWTH_STAT, before.sensitivity() + CORRECT_SENSITIVITY_DELTA);

        short actualDelta = (short) (next - before.sensitivity());
        if (actualDelta > 0) {
            daughterService.setGrowthStats(memberId, gameId, null, null, null, next);
        }
        return actualDelta;
    }

    // 같은 트랜잭션에서 퀴즈 종료 서비스에 전달할 문항별 실제 반영량이다.
    public record AppliedGrade(
            ActionSlot slot,
            Boolean correct,
            short stressDelta,
            short sensitivityDelta,
            Instant appliedAt
    ) {
    }
}