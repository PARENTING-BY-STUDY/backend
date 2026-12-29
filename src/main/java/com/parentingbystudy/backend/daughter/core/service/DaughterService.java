package com.parentingbystudy.backend.daughter.core.service;

import com.parentingbystudy.backend.daughter.core.dto.request.DaughterCreateRequest;
import com.parentingbystudy.backend.daughter.core.dto.response.DaughterCreateResponse;
import com.parentingbystudy.backend.daughter.core.entity.Daughter;
import com.parentingbystudy.backend.daughter.core.entity.DaughterLifecycleState;
import com.parentingbystudy.backend.daughter.core.repository.DaughterRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.ErrorResponse;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import com.parentingbystudy.backend.relationship.service.EmotionAssessmentService;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.MonthDay;
import java.util.List;
import java.util.Set;

@Service
public class DaughterService {

    private static final String CREATE_OPERATION = "POST /v1/games";
    private static final Set<DaughterLifecycleState> ACTIVE_STATES =
            Set.of(DaughterLifecycleState.RAISING, DaughterLifecycleState.RUNAWAY);

    private final DaughterRepository repository;
    private final IdempotencyService idempotencyService;
    private final ResourceAccessService resourceAccessService;
    private final Clock clock;
    private final EmotionAssessmentService emotionAssessmentService;

    public DaughterService(DaughterRepository repository, IdempotencyService idempotencyService,
                           ResourceAccessService resourceAccessService, Clock clock,
                           EmotionAssessmentService emotionAssessmentService) {
        this.repository = repository;
        this.idempotencyService = idempotencyService;
        this.resourceAccessService = resourceAccessService;
        this.clock = clock;
        this.emotionAssessmentService = emotionAssessmentService;
    }

    @Transactional
    public IdempotencyResult<JsonNode> createDaughter(long memberId, String key, DaughterCreateRequest request) {
        validateBirthday(request);

        return idempotencyService.execute(memberId, key, true, CREATE_OPERATION, null, request,
                () -> validateCreationAllowed(memberId),
                () -> new IdempotencyResult<>(HttpStatus.CREATED.value(), saveDaughter(memberId, request)));
    }

    /**
     * 딸의 소유권을 검증하고 잠금 상태에서 현재 육성 정보를 조회한다.
     * 이후 상태 변경까지 일관성을 유지하려면 호출자의 트랜잭션 안에서 사용한다.
     */
    @Transactional
    public DaughterState getDaughterForUpdate(long memberId, long gameId) {
        Daughter daughter = findOwnedDaughterForUpdate(memberId, gameId);

        return new DaughterState(
                daughter.getCurrentGameYear(),
                daughter.getCurrentGameMonth(),
                daughter.getLifecycleState(),
                daughter.getStress()
        );
    }

    /**
     * 연차 전환 조건을 검증한 호출자의 트랜잭션에서
     * 딸의 현재 연차와 월을 다음 해 1월로 변경한다. (SCH-API-003)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void advanceToNextYear(long gameId, int expectedYear) {
        Daughter daughter = repository.findByDaughterIdForUpdate(gameId)
                .orElseThrow(() -> new BusinessException(ErrorCode.GAME_NOT_FOUND));

        daughter.advanceToNextYear(expectedYear);
    }

    /**
     * 월간 전환 조건을 검증한 호출자의 트랜잭션에서
     * 딸의 현재 게임 월을 다음 달로 변경한다.
     * (SCH-API-002, REL-API-006)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void advanceToNextMonth(long gameId, int expectedYear, int expectedMonth) {
        Daughter daughter = repository.findByDaughterIdForUpdate(gameId)
                .orElseThrow(() -> new BusinessException(ErrorCode.GAME_NOT_FOUND));

        daughter.advanceToNextMonth(expectedYear, expectedMonth);
    }

    // 조작 이력과 월간 일정이 함께 확정되도록 호출자의 트랜잭션에 참여한다. (DBG-API-001)
    @Transactional(propagation = Propagation.MANDATORY)
    public void jumpToYearMonth(long memberId, long gameId, short year, short month) {
        findOwnedDaughterForUpdate(memberId, gameId).jumpToYearMonth(year, month);
    }

    private Daughter findOwnedDaughterForUpdate(long memberId, long gameId) {
        Daughter daughter = repository.findByDaughterIdForUpdate(gameId)
                .orElseThrow(() -> new BusinessException(ErrorCode.GAME_NOT_FOUND));

        if (daughter.getMemberId() != memberId) {
            throw new BusinessException(ErrorCode.GAME_ACCESS_DENIED);
        }

        return daughter;
    }

    /**
     * 호감도와 스트레스의 증감량을 반영하고 범위 제한 적용 후
     * 실제 변경된 수치와 변화량을 반환한다. (ACT-API-009)
     */
    @Transactional
    public StatChangeResult changeStats(
            long memberId, long gameId,
            int affectionDelta, int stressDelta) {

        Daughter daughter = findOwnedDaughterForUpdate(memberId, gameId);

        if (daughter.getLifecycleState() == DaughterLifecycleState.ENDED) {
            throw new BusinessException(ErrorCode.GAME_ENDED);
        }

        int previousAffection = daughter.getAffection();
        int previousStress = daughter.getStress();

        daughter.changeStats(affectionDelta, stressDelta);

        return new StatChangeResult(
                daughter.getAffection(),
                daughter.getStress(),
                daughter.getAffection() - previousAffection,
                daughter.getStress() - previousStress
        );
    }

    // 진행 중인 딸을 잠근 뒤 호감도만 조정한다. (REL-API-003)
    @Transactional(propagation = Propagation.MANDATORY)
    public void reduceActiveDaughterAffection(long memberId, int penalty) {
        repository.findByMemberIdAndLifecycleStateIn(memberId, ACTIVE_STATES)
                .ifPresent(daughter -> daughter.changeStats(-penalty, 0));
    }

    /**
     * 전달된 호감도와 스트레스를 최종 수치로 설정한다.
     * 공통 메서드 호출 시 변경 대상에서 제외된 항목은 null로 전달하여 기존 수치를 유지한다.
     * (DBG-API-002)
     */
    @Transactional
    public void setStats(
            long memberId, long gameId,
            Integer affection, Integer stress) {

        Daughter daughter = findOwnedDaughterForUpdate(memberId, gameId);

        if (daughter.getLifecycleState() == DaughterLifecycleState.ENDED) {
            throw new BusinessException(ErrorCode.GAME_ENDED);
        }

        int targetAffection = affection != null
                ? affection : daughter.getAffection();

        int targetStress = stress != null
                ? stress : daughter.getStress();

        try {
            daughter.setStats(targetAffection, targetStress);
        } catch (IllegalArgumentException exception) {
            throw new BusinessException(ErrorCode.DEBUG_VALUE_OUT_OF_RANGE);
        }
    }

    @Transactional
    public DaughterStats getStatsForUpdate(long memberId, long gameId) {
        Daughter daughter = findOwnedDaughterForUpdate(memberId, gameId);
        return new DaughterStats(daughter.getKnowledge(), daughter.getLogic(), daughter.getAgility(),
                daughter.getSensitivity(), daughter.getStress(), daughter.getAffection(), daughter.getLifecycleState());
    }

    @Transactional
    public void setGrowthStats(long memberId, long gameId, Integer knowledge, Integer logic,
                               Integer agility, Integer sensitivity) {
        Daughter daughter = findOwnedDaughterForUpdate(memberId, gameId);
        if (daughter.getLifecycleState() == DaughterLifecycleState.ENDED) {
            throw new BusinessException(ErrorCode.GAME_ENDED);
        }
        try {
            daughter.setGrowthStats(knowledge, logic, agility, sensitivity);
        } catch (IllegalArgumentException exception) {
            throw new BusinessException(ErrorCode.DEBUG_VALUE_OUT_OF_RANGE);
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void markRunaway(long gameId) {
        Daughter daughter = repository.findByDaughterIdForUpdate(gameId)
                .orElseThrow(() -> new BusinessException(ErrorCode.GAME_NOT_FOUND));
        daughter.markRunaway();
    }

    // 딸의 소유권을 확인한 후 육성 상태를 ENDED로 변경한다. (END-API-001)
    @Transactional(propagation = Propagation.MANDATORY)
    public void markEnded(long memberId, long gameId) {
        Daughter daughter = findOwnedDaughterForUpdate(memberId, gameId);
        daughter.markEnded();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void markReturnedFromRunaway(long memberId, long gameId) {
        Daughter daughter = findOwnedDaughterForUpdate(memberId, gameId);
        if (daughter.getLifecycleState() != DaughterLifecycleState.RUNAWAY) {
            throw new BusinessException(ErrorCode.NOT_RUNAWAY);
        }
        daughter.markReturnedFromRunaway();
    }

    private void validateBirthday(DaughterCreateRequest request) {
        try {
            MonthDay.of(request.birthMonth(), request.birthDay());
        } catch (DateTimeException exception) {
            throw new BusinessException(ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError("birthDay", "해당 월에 존재하는 날짜를 입력해 주세요.")));
        }
    }

    private void validateCreationAllowed(long memberId) {
        boolean hasEnding = repository.lockMemberAndCheckEnding(memberId)
                .orElseThrow(() -> new BusinessException(ErrorCode.AUTH_TOKEN_INVALID));

        if (repository.existsByMemberIdAndLifecycleStateIn(memberId, ACTIVE_STATES)) {
            throw new BusinessException(ErrorCode.GAME_ALREADY_EXISTS);
        }

        if (hasEnding) {
            try {
                resourceAccessService.requireSubscription(memberId);
            } catch (BusinessException exception) {
                if (exception.getErrorCode() == ErrorCode.SUBSCRIPTION_REQUIRED) {
                    throw new BusinessException(ErrorCode.NEW_DAUGHTER_SUBSCRIPTION_REQUIRED);
                }
                throw exception;
            }
        }
    }

    private DaughterCreateResponse saveDaughter(long memberId, DaughterCreateRequest request) {
        Daughter daughter = new Daughter(memberId, request.name(), request.birthMonth(), request.birthDay(),
                clock.instant());
        try {
            repository.saveAndFlush(daughter);
        } catch (DataIntegrityViolationException exception) {
            if (exception.getCause() instanceof ConstraintViolationException violation
                    && "uq_daughter_active".equals(violation.getConstraintName())) {
                throw new BusinessException(ErrorCode.GAME_ALREADY_EXISTS);
            }
            throw exception;
        }

        emotionAssessmentService.getOrInitializeCurrentAssessment(daughter.getDaughterId());

        return new DaughterCreateResponse(
                daughter.getDaughterId().toString(),
                daughter.getCurrentGameYear(),
                daughter.getCurrentGameMonth(),
                new DaughterCreateResponse.DaughterInfo(daughter.getName(), daughter.getBirthMonth(),
                        daughter.getBirthDay(), daughter.getAge(), daughter.getAppearanceStage()),
                new DaughterCreateResponse.Stats(daughter.getAffection(), daughter.getKnowledge(),
                        daughter.getLogic(), daughter.getAgility(), daughter.getSensitivity(), daughter.getStress()));
    }

    public record StatChangeResult(
            int affection,
            int stress,
            int affectionDelta,
            int stressDelta
    ) {
    }

    public record DaughterStats(int knowledge, int logic, int agility, int sensitivity,
                                int stress, int affection, DaughterLifecycleState lifecycleState) {
    }

    public record DaughterState(
            short year,
            short month,
            DaughterLifecycleState lifecycleState,
            short stress
    ) {
    }
}
