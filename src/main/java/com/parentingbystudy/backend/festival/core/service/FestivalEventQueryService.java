package com.parentingbystudy.backend.festival.core.service;

import com.parentingbystudy.backend.festival.core.dto.response.FestivalEventItemResponse;
import com.parentingbystudy.backend.festival.core.dto.response.FestivalEventsResponse;
import com.parentingbystudy.backend.festival.core.dto.response.FestivalResultResponse;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.entity.FestivalState;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.festival.result.entity.FestivalResult;
import com.parentingbystudy.backend.festival.result.repository.FestivalResultRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.ErrorResponse;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class FestivalEventQueryService {

    private static final List<FestivalEventItemResponse> ALL_EVENTS = Arrays.stream(FestivalEventKind.values())
            .map(FestivalEventItemResponse::from)
            .toList();

    private final FestivalDaughterReader daughterReader;
    private final FestivalRepository festivalRepository;
    private final FestivalResultRepository festivalResultRepository;

    /**
     * 요청 연차의 수확제 종목 목록과 진행 상태를 조회한다 (FES-API-012).
     * 지난 연차의 종료 기록(COMPLETED·SKIPPED·RUNAWAY_ABSENT)은 10월이 아니어도 조회할 수 있다.
     */
    @Transactional(readOnly = true)
    public FestivalEventsResponse getFestivalEvents(Long memberId, Long gameId, int year) {
        validateParameters(gameId, year);

        FestivalDaughterSnapshot daughter = daughterReader.findById(gameId)
                .orElseThrow(() -> new BusinessException(ErrorCode.GAME_NOT_FOUND));

        if (!Objects.equals(daughter.memberId(), memberId)) {
            throw new BusinessException(ErrorCode.GAME_ACCESS_DENIED);
        }

        Festival festival = festivalRepository.findByDaughterIdAndGameYear(gameId, year)
                .orElse(null);

        if (festival != null && festival.getFestivalState().isTerminal()) {
            return buildTerminalResponse(festival);
        }

        // 종료되지 않은 연차는 현재 게임 연도와 10월이 일치할 때만 수확제 화면을 연다 (FES-API-012)
        if (!isFestivalOpenFor(daughter, year)) {
            throw new BusinessException(ErrorCode.FESTIVAL_NOT_OPEN);
        }

        // 가출 중인 10월은 불참 상태가 아직 저장되지 않았더라도 읽기 전용으로 RUNAWAY_ABSENT를 반환
        if (daughter.runaway()) {
            return new FestivalEventsResponse(
                    FestivalState.RUNAWAY_ABSENT.toApiCode(),
                    false,
                    ALL_EVENTS,
                    null,
                    null,
                    null,
                    null
            );
        }

        if (festival == null || festival.getFestivalState() == FestivalState.PENDING) {
            return new FestivalEventsResponse(
                    FestivalState.PENDING.toApiCode(),
                    true,
                    ALL_EVENTS,
                    null,
                    null,
                    null,
                    null
            );
        }

        return buildInProgressResponse(festival);
    }

    private void validateParameters(Long gameId, int year) {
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

    private FestivalEventsResponse buildInProgressResponse(Festival festival) {
        FestivalContentState contentState = festival.getContentState();
        String failureReason = contentState == FestivalContentState.FAILED
                ? festival.getContentFailureReason()
                : null;

        return new FestivalEventsResponse(
                festival.getFestivalState().toApiCode(),
                true,
                ALL_EVENTS,
                festival.getEventKind() != null ? festival.getEventKind().name() : null,
                contentState != null ? contentState.toApiCode() : null,
                failureReason,
                null
        );
    }

    private FestivalEventsResponse buildTerminalResponse(Festival festival) {
        FestivalState state = festival.getFestivalState();
        if (state == FestivalState.RUNAWAY_ABSENT) {
            return new FestivalEventsResponse(
                    state.toApiCode(),
                    false,
                    ALL_EVENTS,
                    null,
                    null,
                    null,
                    null
            );
        }
        if (state == FestivalState.SKIPPED) {
            return new FestivalEventsResponse(
                    state.toApiCode(),
                    true,
                    ALL_EVENTS,
                    null,
                    null,
                    null,
                    null
            );
        }

        FestivalEventKind eventKind = festival.getEventKind();
        FestivalResult result = festival.getFestivalId() == null
                ? null
                : festivalResultRepository.findByFestivalId(festival.getFestivalId()).orElse(null);

        FestivalResultResponse resultResponse = (eventKind != null && result != null)
                ? FestivalResultResponse.of(eventKind, result)
                : null;

        return new FestivalEventsResponse(
                state.toApiCode(),
                true,
                ALL_EVENTS,
                eventKind != null ? eventKind.name() : null,
                festival.getContentState() != null ? festival.getContentState().toApiCode() : null,
                null,
                resultResponse
        );
    }
}
