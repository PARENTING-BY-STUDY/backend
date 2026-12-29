package com.parentingbystudy.backend.festival.core.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "tbl_festival")
@Getter
@Builder(toBuilder = true)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class Festival {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "festival_id", nullable = false)
    private Long festivalId;

    @Column(name = "daughter_id", nullable = false)
    private Long daughterId;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "game_year", nullable = false, columnDefinition = "smallint")
    private int gameYear;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_kind", length = 24)
    private FestivalEventKind eventKind;

    @Enumerated(EnumType.STRING)
    @Column(name = "festival_state", nullable = false, length = 24)
    private FestivalState festivalState;

    @Enumerated(EnumType.STRING)
    @Column(name = "content_state", length = 24)
    private FestivalContentState contentState;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "content_retry_count", nullable = false, columnDefinition = "smallint")
    private int contentRetryCount;

    @Column(name = "content_failure_reason", columnDefinition = "text")
    private String contentFailureReason;

    @Enumerated(EnumType.STRING)
    @Column(name = "content_failure_step", length = 24)
    private FestivalFailureStep contentFailureStep;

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

    public static Festival startSkipped(Long daughterId, int gameYear) {
        return Festival.builder()
                .daughterId(daughterId)
                .gameYear(gameYear)
                .festivalState(FestivalState.SKIPPED)
                .contentRetryCount(0)
                .build();
    }

    // 가출로 10월 수확제에 불참한 경우 해당 연차의 기록을 생성한다. (SCH-API-002, REL-API-006)
    public static Festival startRunawayAbsent(Long daughterId, int gameYear) {
        return Festival.builder()
                .daughterId(daughterId)
                .gameYear(gameYear)
                .festivalState(FestivalState.RUNAWAY_ABSENT)
                .contentRetryCount(0)
                .build();
    }

    public boolean hasSelectedEvent() {
        return eventKind != null || festivalState == FestivalState.IN_PROGRESS;
    }

    public boolean canRetryContent() {
        return festivalState == FestivalState.IN_PROGRESS
                && eventKind != null
                && contentState == FestivalContentState.FAILED;
    }

    public Festival selectEvent(FestivalEventKind selectedEventKind, FestivalContentState initialContentState) {
        return toBuilder()
                .eventKind(selectedEventKind)
                .festivalState(FestivalState.IN_PROGRESS)
                .contentState(initialContentState)
                .contentFailureReason(null)
                .contentFailureStep(null)
                .build();
    }

    // 최종 실패(FAILED) 이후 수동 재시도 시 새 자동 재시도 사이클을 시작한다 (FES-API-010, D-수확제-02)
    public Festival retryContent(FestivalContentState nextContentState) {
        FestivalContentState resolvedState = nextContentState != null
                ? nextContentState
                : FestivalContentState.PROCESSING;
        return toBuilder()
                .contentState(resolvedState)
                .contentRetryCount(0)
                .contentFailureReason(null)
                .contentFailureStep(null)
                .build();
    }

    // 다음 라운드 경기가 만들어지면 해당 경기의 문제 생성을 새로 시작한다. (FES-007)
    public Festival startNextRoundContent() {
        return retryContent(FestivalContentState.PROCESSING);
    }

    public Festival completeContent() {
        return toBuilder()
                .contentState(FestivalContentState.COMPLETED)
                .contentFailureReason(null)
                .contentFailureStep(null)
                .build();
    }

    public Festival scheduleContentRetry() {
        return toBuilder()
                .contentState(FestivalContentState.PROCESSING)
                .contentRetryCount(contentRetryCount + 1)
                .build();
    }

    public Festival failContent(FestivalFailureStep failureStep, String failureReason) {
        return toBuilder()
                .contentState(FestivalContentState.FAILED)
                .contentFailureStep(failureStep)
                .contentFailureReason(failureReason)
                .build();
    }

    public Festival skip() {
        return toBuilder()
                .eventKind(null)
                .festivalState(FestivalState.SKIPPED)
                .contentState(null)
                .contentFailureReason(null)
                .contentFailureStep(null)
                .build();
    }

    // 종목 선택 전 수확제를 가출 불참으로 변경한다. (SCH-API-002, REL-API-006)
    public Festival markRunawayAbsent() {
        if (festivalState == FestivalState.RUNAWAY_ABSENT) {
            return this;
        }

        if (festivalState != FestivalState.PENDING) {
            throw new IllegalStateException("종목 선택 전 수확제만 가출 불참으로 변경할 수 있습니다.");
        }

        return toBuilder()
                .eventKind(null)
                .festivalState(FestivalState.RUNAWAY_ABSENT)
                .contentState(null)
                .contentRetryCount(0)
                .contentFailureReason(null)
                .contentFailureStep(null)
                .build();
    }

    public Festival complete() {
        return toBuilder()
                .festivalState(FestivalState.COMPLETED)
                .build();
    }

    public Festival withFestivalId(Long assignedFestivalId) {
        return toBuilder()
                .festivalId(assignedFestivalId)
                .build();
    }
}
