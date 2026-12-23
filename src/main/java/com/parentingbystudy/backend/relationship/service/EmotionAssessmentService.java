package com.parentingbystudy.backend.relationship.service;

import com.parentingbystudy.backend.daughter.core.entity.Daughter;
import com.parentingbystudy.backend.daughter.core.entity.DaughterLifecycleState;
import com.parentingbystudy.backend.daughter.core.repository.DaughterRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.relationship.entity.EmotionAssessment;
import com.parentingbystudy.backend.relationship.entity.EmotionCode;
import com.parentingbystudy.backend.relationship.repository.EmotionAssessmentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

@Service
@RequiredArgsConstructor
public class EmotionAssessmentService {

    private static final int DEPRESSED_MIN_STRESS = 160;
    private static final int ANGRY_MAX_AFFECTION = 20;
    private static final int HAPPY_MIN_AFFECTION = 70;
    private static final int HAPPY_MAX_STRESS = 40;
    private static final int FESTIVAL_MONTH = 10;
    private static final int INITIAL_GAME_YEAR = 1;
    private static final int INITIAL_GAME_MONTH = 1;

    private final DaughterRepository daughterRepository;
    private final EmotionAssessmentRepository assessmentRepository;
    private final Clock clock;

    /**
     * 새 딸은 평범으로 시작한다. 감정 이력이 없는 기존 딸도 같은 초기값을 한 번만 기록한다.
     * (REL-API-001)
     */
    @Transactional
    public EmotionResult getOrInitializeCurrentAssessment(long gameId) {
        return currentOrInitialize(requireDaughterForUpdate(gameId));
    }

    /**
     * 일반 월 행동칸 3개가 완료된 뒤 가출 판정에 이어 호출한다.
     * 호출자는 월간 일정 완료 및 다음 월 전환과 같은 트랜잭션에서,
     * 현재 월의 일정 상태를 COMPLETED로 변경하기 전에 한 번 호출한다. (SCH-API-002)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public EmotionResult assessAtMonthEnd(long gameId, int completedYear, int completedMonth) {
        Daughter daughter = requireDaughterForUpdate(gameId);

        if (daughter.getLifecycleState() != DaughterLifecycleState.RAISING
                || daughter.getCurrentGameYear() != completedYear || daughter.getCurrentGameMonth() != completedMonth
                || completedMonth == FESTIVAL_MONTH
                || assessmentRepository.hasRunawayInMonth(gameId, completedYear, completedMonth)
                || !assessmentRepository.isMonthReadyForAssessment(gameId, completedYear, completedMonth)) {
            return currentOrInitialize(daughter);
        }

        return assess(daughter);
    }

    /**
     * 가출 복귀로 스트레스를 낮추고 육성 상태를 복구한 직후 호출한다.
     * 복귀 이력의 완료 및 중복 요청 검증은 호출자가 같은 트랜잭션에서 처리한다. (REL-API-005)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public EmotionResult assessAfterRunawayReturn(long gameId) {
        Daughter daughter = requireDaughterForUpdate(gameId);
        if (daughter.getLifecycleState() != DaughterLifecycleState.RAISING) {
            return currentOrInitialize(daughter);
        }
        return assess(daughter);
    }

    private Daughter requireDaughterForUpdate(long gameId) {
        return daughterRepository.findByDaughterIdForUpdate(gameId)
                .orElseThrow(() -> new BusinessException(ErrorCode.GAME_NOT_FOUND));
    }

    private EmotionResult currentOrInitialize(Daughter daughter) {
        EmotionAssessment assessment = assessmentRepository
                .findFirstByDaughterIdOrderByAssessedAtDescEmotionAssessmentIdDesc(daughter.getDaughterId())
                .orElseGet(() -> assessmentRepository.save(new EmotionAssessment(
                        daughter.getDaughterId(), EmotionCode.NEUTRAL,
                        INITIAL_GAME_YEAR, INITIAL_GAME_MONTH, daughter.getBeganAt())));
        return toResult(assessment);
    }

    private EmotionResult assess(Daughter daughter) {
        currentOrInitialize(daughter);

        EmotionCode emotion = determineEmotion(daughter.getAffection(), daughter.getStress());
        EmotionAssessment saved = assessmentRepository.save(new EmotionAssessment(
                daughter.getDaughterId(), emotion, daughter.getCurrentGameYear(),
                daughter.getCurrentGameMonth(), clock.instant()));
        return toResult(saved);
    }

    // 우울 > 화남 > 행복 > 평범 순서로 판정한다. (REL-API-001)
    private EmotionCode determineEmotion(int affection, int stress) {
        if (stress >= DEPRESSED_MIN_STRESS) {
            return EmotionCode.DEPRESSED;
        }
        if (affection <= ANGRY_MAX_AFFECTION) {
            return EmotionCode.ANGRY;
        }
        if (affection >= HAPPY_MIN_AFFECTION && stress <= HAPPY_MAX_STRESS) {
            return EmotionCode.HAPPY;
        }
        return EmotionCode.NEUTRAL;
    }

    private EmotionResult toResult(EmotionAssessment assessment) {
        return new EmotionResult(assessment.getEmotionAssessmentId(), assessment.getEmotionCode(),
                assessment.getAssessedAt());
    }

    public record EmotionResult(long assessmentId, EmotionCode emotion, Instant assessedAt) {
    }
}
