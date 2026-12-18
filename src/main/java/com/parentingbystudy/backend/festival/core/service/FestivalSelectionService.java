package com.parentingbystudy.backend.festival.core.service;

import com.parentingbystudy.backend.festival.bracket.service.FestivalBracketService;
import com.parentingbystudy.backend.festival.content.service.FestivalContentGenerationStarter;
import com.parentingbystudy.backend.festival.core.dto.response.FestivalSelectionResponse;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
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
public class FestivalSelectionService {

    private final FestivalDaughterReader daughterReader;
    private final FestivalRepository festivalRepository;
    private final FestivalBracketService festivalBracketService;
    private final FestivalContentGenerationStarter contentGenerationStarter;

    /**
     * 10월 수확제 종목을 1개 확정하고 대진 생성(FES-API-009)과 선택 종목 문제 생성(AI-API-004)을 시작한다 (FES-API-001).
     */
    @Transactional
    public FestivalSelectionResponse selectEvent(Long memberId, Long gameId, int year, String eventType) {
        validatePathParameters(gameId, year);
        FestivalEventKind selectedEvent = parseEventKind(eventType);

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
        if (existing != null && existing.hasSelectedEvent()) {
            throw new BusinessException(ErrorCode.FESTIVAL_EVENT_ALREADY_SELECTED);
        }

        if (!isFestivalOpenFor(daughter, year)) {
            throw new BusinessException(ErrorCode.FESTIVAL_NOT_OPEN);
        }
        if (daughter.runaway()) {
            throw new BusinessException(ErrorCode.DAUGHTER_RUNAWAY);
        }

        Festival selected = existing == null
                ? Festival.startSelection(gameId, year, selectedEvent, FestivalContentState.PENDING)
                : existing.selectEvent(selectedEvent, FestivalContentState.PENDING);

        Festival saved = festivalRepository.save(selected);
        if (saved.getFestivalId() == null) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }

        // 선택 확정 직후 대진 생성(FES-API-009)과 선택 종목 1종 문제 생성(AI-API-004)을 시작한다 (D-수확제-02)
        festivalBracketService.generateBracket(saved.getFestivalId());

        FestivalContentState startedState = contentGenerationStarter.startGeneration(
                saved.getFestivalId(),
                gameId,
                year,
                selectedEvent
        );
        FestivalContentState finalContentState = startedState != null
                ? startedState
                : FestivalContentState.PENDING;

        if (finalContentState != saved.getContentState()) {
            saved = festivalRepository.save(saved.selectEvent(selectedEvent, finalContentState));
        }

        return new FestivalSelectionResponse(
                year,
                selectedEvent.name(),
                saved.getContentState().toApiCode()
        );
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

    private FestivalEventKind parseEventKind(String eventType) {
        if (eventType == null || eventType.isBlank()) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError("eventType", "종목을 선택해 주세요."))
            );
        }
        try {
            return FestivalEventKind.valueOf(eventType.trim());
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError("eventType", "허용되지 않은 종목입니다."))
            );
        }
    }

    private boolean isFestivalOpenFor(FestivalDaughterSnapshot daughter, int year) {
        return daughter.currentGameYear() == year
                && daughter.currentGameMonth() == FestivalConstants.FESTIVAL_MONTH;
    }
}
