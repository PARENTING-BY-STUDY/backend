package com.parentingbystudy.backend.document.entity;

import jakarta.persistence.*;
import lombok.Getter;

import java.time.Instant;

// 공통 학습 자료의 단계별 처리 시도와 결과 반영 여부를 관리하는 Entity
@Getter
@Entity
@Table(
        name = "tbl_source_processing_attempt",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_18_1",
                columnNames = {"source_id", "stage_code", "attempt_no"}
        )
)
public class SourceProcessingAttempt {

    // 처리 시도 한 건을 식별하는 번호. DB에서 자동으로 생성한다.
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "source_attempt_id")
    private Long sourceAttemptId;

    // 이 시도가 처리하는 공통 원본 자료
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "source_id", nullable = false, updatable = false)
    private Source source;

    // 원문 추출, 색인 등 이 시도가 맡은 처리 단계
    @Enumerated(EnumType.STRING)
    @Column(name = "stage_code", nullable = false, length = 24, updatable = false)
    private SourceProcessingStage stageCode;

    // 원본 자료와 처리 단계별로 첫 시도는 1번이다.
    // 재시도할 때는 이전 기록을 남기고 다음 번호로 새 시도를 등록한다.
    @Column(name = "attempt_no", nullable = false, updatable = false)
    private int attemptNo;

    // 이 시도의 현재 상태 (대기, 처리 중, 완료, 실패)
    @Enumerated(EnumType.STRING)
    @Column(name = "status_code", nullable = false, length = 24)
    private SourceProcessingStatus statusCode;

    // 처리 결과의 검증 내용. 기록한 내용이 없으면 null이다.
    @Column(name = "validation_result", columnDefinition = "text")
    private String validationResult;

    // 실패 원인을 설명하는 메시지
    @Column(name = "failure_reason", columnDefinition = "text")
    private String failureReason;

    // 자료 처리 상태 조회에 사용하는 실패 코드
    @Column(name = "failure_code", length = 64)
    private String failureCode;

    // 이 시도에서 사용한 토큰 수. 기록하지 않은 경우 null이다.
    @Column(name = "token_count")
    private Integer tokenCount;

    // 원문 추출은 실제 시작 시각, 색인은 시도 등록 시각을 기록한다.
// 색인을 처리 중으로 전환해도 등록 시각을 유지한다.
    @Column(name = "started_at", nullable = false, updatable = false)
    private Instant startedAt;

    // 처리가 성공 또는 실패로 끝난 시각. 종료 전에는 null이다.
    @Column(name = "finished_at")
    private Instant finishedAt;

    // Spring이 처리 결과를 반영한 시각. 반영 전에는 null이다.
    @Column(name = "applied_at")
    private Instant appliedAt;

    // JPA 조회용 기본 생성자. 검증 없이 객체를 생성하는 것을 제한
    protected SourceProcessingAttempt() {
    }

    // 원문 추출 완료 행과 색인 대기 행을 만들 때 공통으로 사용한다.
    // 원본 자료, 시도 순번, 시작·종료·반영 시각을 검증한다.
    private SourceProcessingAttempt(
            Source source, SourceProcessingStage stageCode, int attemptNo,
            SourceProcessingStatus statusCode, Instant startedAt,
            Instant finishedAt, Instant appliedAt) {

        if (source == null) {
            throw new IllegalArgumentException("공통 학습 자료는 필수입니다.");
        }

        if (attemptNo < 1) {
            throw new IllegalArgumentException("시도 순번은 1 이상이어야 합니다.");
        }

        if (startedAt == null) {
            throw new IllegalArgumentException("시도의 시작 시각은 필수입니다.");
        }

        if (finishedAt != null && finishedAt.isBefore(startedAt)) {
            throw new IllegalArgumentException("종료 시각은 시작 시각보다 빠를 수 없습니다.");
        }

        if (appliedAt != null && (finishedAt == null || appliedAt.isBefore(finishedAt))) {
            throw new IllegalArgumentException("반영 시각은 종료 시각과 같거나 그 이후여야 합니다.");
        }

        this.source = source;
        this.stageCode = stageCode;
        this.attemptNo = attemptNo;
        this.statusCode = statusCode;
        this.startedAt = startedAt;
        this.finishedAt = finishedAt;
        this.appliedAt = appliedAt;
    }

    // 업로드 중 Spring이 완료한 PDF 텍스트 추출 결과를 기록한다.
    public static SourceProcessingAttempt completedTextExtraction(
            Source source, int attemptNo,
            Instant startedAt, Instant finishedAt, Instant appliedAt) {

        if (finishedAt == null || appliedAt == null) {
            throw new IllegalArgumentException("완료된 원문 추출에는 종료 시각과 반영 시각이 필요합니다.");
        }

        return new SourceProcessingAttempt(
                source, SourceProcessingStage.TEXT_EXTRACTION, attemptNo,
                SourceProcessingStatus.COMPLETED, startedAt, finishedAt, appliedAt
        );
    }

    // AI 서버에 넘길 색인 시도를 대기 상태로 등록한다.
    public static SourceProcessingAttempt pendingIndexing(
            Source source, int attemptNo, Instant registeredAt) {
        return pending(source, SourceProcessingStage.INDEXING, attemptNo, registeredAt);
    }

    public static SourceProcessingAttempt pending(
            Source source, SourceProcessingStage stageCode, int attemptNo, Instant registeredAt) {
        if (stageCode == null) {
            throw new IllegalArgumentException("처리 단계는 필수입니다.");
        }
        return new SourceProcessingAttempt(
                source, stageCode, attemptNo,
                SourceProcessingStatus.PENDING, registeredAt, null, null
        );
    }

    // 대기 중인 색인·커리큘럼만 시작해 중복 실행을 막는다. (DOC-API-013)
    public void startProcessing() {
        boolean startable = stageCode == SourceProcessingStage.INDEXING
                || stageCode == SourceProcessingStage.CURRICULUM;
        if (!startable || statusCode != SourceProcessingStatus.PENDING) {
            throw new IllegalStateException("대기 중인 색인·커리큘럼 시도만 처리 중으로 전환할 수 있습니다.");
        }

        this.statusCode = SourceProcessingStatus.PROCESSING;
    }

    // 커리큘럼 저장 성공을 기록한다. 반영 시각은 applyResult가 남긴다. (DOC-API-013)
    public void complete(Instant finishedAt) {
        // 색인 완료는 AI 서버가 기록한다.
        if (stageCode != SourceProcessingStage.CURRICULUM) {
            throw new IllegalStateException("커리큘럼 작업만 완료 처리할 수 있습니다.");
        }
        requireProcessing(finishedAt);

        this.statusCode = SourceProcessingStatus.COMPLETED;
        this.finishedAt = finishedAt;
    }

    // 커리큘럼 저장 실패와 색인 요청 실패를 기록한다. 실패 코드는 상태 조회와 재시도 판단에 사용한다.
    public void fail(Instant finishedAt, String failureCode, String failureReason) {
        requireProcessing(finishedAt);

        if (failureCode == null || failureCode.isBlank()) {
            throw new IllegalArgumentException("실패 코드는 필수입니다.");
        }

        if (failureReason == null || failureReason.isBlank()) {
            throw new IllegalArgumentException("실패 사유는 필수입니다.");
        }

        this.statusCode = SourceProcessingStatus.FAILED;
        this.finishedAt = finishedAt;
        this.failureCode = failureCode;
        this.failureReason = failureReason;
    }

    // 처리 중인 작업만 종료한다. 종료 시각은 시작 시각보다 빠를 수 없다.
    private void requireProcessing(Instant finishedAt) {
        if (statusCode != SourceProcessingStatus.PROCESSING) {
            throw new IllegalStateException("처리 중인 작업만 종료할 수 있습니다.");
        }

        if (finishedAt == null || finishedAt.isBefore(startedAt)) {
            throw new IllegalArgumentException("종료 시각은 시작 시각보다 빠를 수 없습니다.");
        }
    }

    // 콜백과 배치가 같은 처리 결과를 두 번 반영하지 않도록 최초 반영 시각을 남긴다.
    public void markApplied(Instant appliedAt) {
        if (this.appliedAt != null) {
            throw new IllegalStateException("이미 반영된 처리 시도입니다.");
        }

        if ((statusCode != SourceProcessingStatus.COMPLETED
                && statusCode != SourceProcessingStatus.FAILED) || finishedAt == null) {
            throw new IllegalStateException("종료된 처리 시도만 반영할 수 있습니다.");
        }

        if (appliedAt == null || appliedAt.isBefore(finishedAt)) {
            throw new IllegalArgumentException("반영 시각은 종료 시각과 같거나 그 이후여야 합니다.");
        }

        this.appliedAt = appliedAt;
    }
}
