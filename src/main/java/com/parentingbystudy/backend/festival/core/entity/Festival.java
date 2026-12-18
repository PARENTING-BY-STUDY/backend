package com.parentingbystudy.backend.festival.core.entity;

import lombok.Builder;
import lombok.Getter;

// ERD tbl_festival 대응 모델. 초기 Flyway 스키마 머지 후 JPA @Entity 매핑 전환 예정
@Getter
@Builder
public class Festival {

    private final Long festivalId;
    private final Long daughterId;
    private final int gameYear;
    private final FestivalEventKind eventKind;
    private final FestivalState festivalState;
    private final FestivalContentState contentState;
    private final int contentRetryCount;
    private final String contentFailureReason;
    private final FestivalFailureStep contentFailureStep;

    public static Festival startSelection(
            Long daughterId,
            int gameYear,
            FestivalEventKind eventKind,
            FestivalContentState initialContentState
    ) {
        return Festival.builder()
                .daughterId(daughterId)
                .gameYear(gameYear)
                .eventKind(eventKind)
                .festivalState(FestivalState.IN_PROGRESS)
                .contentState(initialContentState)
                .contentRetryCount(0)
                .build();
    }

    public boolean hasSelectedEvent() {
        return eventKind != null || festivalState == FestivalState.IN_PROGRESS;
    }

    public Festival selectEvent(FestivalEventKind selectedEventKind, FestivalContentState initialContentState) {
        return Festival.builder()
                .festivalId(festivalId)
                .daughterId(daughterId)
                .gameYear(gameYear)
                .eventKind(selectedEventKind)
                .festivalState(FestivalState.IN_PROGRESS)
                .contentState(initialContentState)
                .contentRetryCount(contentRetryCount)
                .contentFailureReason(null)
                .contentFailureStep(null)
                .build();
    }

    public Festival withFestivalId(Long assignedFestivalId) {
        return Festival.builder()
                .festivalId(assignedFestivalId)
                .daughterId(daughterId)
                .gameYear(gameYear)
                .eventKind(eventKind)
                .festivalState(festivalState)
                .contentState(contentState)
                .contentRetryCount(contentRetryCount)
                .contentFailureReason(contentFailureReason)
                .contentFailureStep(contentFailureStep)
                .build();
    }
}
