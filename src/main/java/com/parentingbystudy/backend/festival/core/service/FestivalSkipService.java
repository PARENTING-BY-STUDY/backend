package com.parentingbystudy.backend.festival.core.service;

import com.parentingbystudy.backend.festival.core.dto.response.FestivalSkipResponse;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.ErrorResponse;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class FestivalSkipService {

    private final FestivalDaughterReader daughterReader;
    private final FestivalRepository festivalRepository;
    private final FestivalMonthTransitionStarter monthTransitionStarter;

    /**
     * 10월 수확제 종목 선택 전에 참여를 건너뛰고 등급·보상 없이 11월 전환을 호출한다 (FES-API-007).
     */
    @Transactional
    public FestivalSkipResponse skipFestival(Long memberId, Long gameId, int year) {
        validatePathParameters(gameId, year);

        FestivalDaughterSnapshot daughter = daughterReader.findById(gameId)
                .orElseThrow(() -> new BusinessException(ErrorCode.GAME_NOT_FOUND));

        if (!Objects.equals(daughter.memberId(), memberId)) {
            throw new BusinessException(ErrorCode.GAME_ACCESS_DENIED);
        }

        Festival existing = festivalRepository.findByDaughterIdAndGameYear(gameId, year)
                .orElse(null);

        if (existing != null && existing.getFestivalState().isTerminal()) {
            throw new BusinessException(ErrorCode.FESTIVAL_ALREADY_FINISHED);
        }
        // 종목을 고른 뒤에는 건너뛸 수 없고 경기 기권(FES-API-011)으로만 중단한다 (D-수확제-05)
        if (existing != null && existing.hasSelectedEvent()) {
            throw new BusinessException(ErrorCode.FESTIVAL_ALREADY_STARTED);
        }

        if (!isFestivalOpenFor(daughter, year)) {
            throw new BusinessException(ErrorCode.FESTIVAL_NOT_OPEN);
        }
        // 10월 가출 중에는 직접 건너뛰기(SKIPPED)를 막고 SCH-API-002의 가출 불참(RUNAWAY_ABSENT)과 구분한다 (FES-API-007)
        if (daughter.runaway()) {
            throw new BusinessException(ErrorCode.DAUGHTER_RUNAWAY);
        }

        Festival skipped = existing == null
                ? Festival.startSkipped(gameId, year)
                : existing.skip();
        festivalRepository.save(skipped);

        int nextMonth = monthTransitionStarter.transitionAfterFestivalSkip(gameId, year);
        return new FestivalSkipResponse(year, true, nextMonth);
    }

    private void validatePathParameters(Long gameId, int year) {
        if (gameId == null || gameId < 1) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError("gameId", "1 이상의 정수여야 합니다."))
            );
        }
        if (year < FestivalConstants.MIN_GAME_YEAR || year > FestivalConstants.MAX_GAME_YEAR) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError(
                            "year",
                            FestivalConstants.MIN_GAME_YEAR + "~" + FestivalConstants.MAX_GAME_YEAR + " 범위여야 합니다."
                    ))
            );
        }
    }

    private boolean isFestivalOpenFor(FestivalDaughterSnapshot daughter, int year) {
        return daughter.currentGameYear() == year
                && daughter.currentGameMonth() == FestivalConstants.FESTIVAL_MONTH;
    }
}
