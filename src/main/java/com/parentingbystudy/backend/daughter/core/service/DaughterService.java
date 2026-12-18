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
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.MonthDay;
import java.util.EnumSet;
import java.util.List;

@Service
public class DaughterService {

    private static final String CREATE_OPERATION = "POST /v1/games";

    private final DaughterRepository repository;
    private final IdempotencyService idempotencyService;
    private final ResourceAccessService resourceAccessService;
    private final Clock clock;

    public DaughterService(DaughterRepository repository, IdempotencyService idempotencyService,
                           ResourceAccessService resourceAccessService, Clock clock) {
        this.repository = repository;
        this.idempotencyService = idempotencyService;
        this.resourceAccessService = resourceAccessService;
        this.clock = clock;
    }

    @Transactional
    public IdempotencyResult<JsonNode> createDaughter(long memberId, String key, DaughterCreateRequest request) {
        validateBirthday(request);

        return idempotencyService.execute(memberId, key, true, CREATE_OPERATION, null, request,
                () -> validateCreationAllowed(memberId),
                () -> new IdempotencyResult<>(HttpStatus.CREATED.value(), saveDaughter(memberId, request)));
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

        if (repository.existsByMemberIdAndLifecycleStateIn(memberId,
                EnumSet.of(DaughterLifecycleState.RAISING, DaughterLifecycleState.RUNAWAY))) {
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

        return new DaughterCreateResponse(
                daughter.getDaughterId().toString(),
                daughter.getCurrentGameYear(),
                daughter.getCurrentGameMonth(),
                new DaughterCreateResponse.DaughterInfo(daughter.getName(), daughter.getBirthMonth(),
                        daughter.getBirthDay(), daughter.getAge(), daughter.getAppearanceStage()),
                new DaughterCreateResponse.Stats(daughter.getAffection(), daughter.getKnowledge(),
                        daughter.getLogic(), daughter.getAgility(), daughter.getSensitivity(), daughter.getStress()));
    }
}
