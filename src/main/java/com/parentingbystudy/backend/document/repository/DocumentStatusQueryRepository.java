package com.parentingbystudy.backend.document.repository;

import com.parentingbystudy.backend.document.entity.SourceProcessingStage;
import com.parentingbystudy.backend.document.entity.SourceProcessingStatus;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

// 자료 처리 상태 판정에 필요한 사실과 소주제 목록만 읽는다.
@Repository
@RequiredArgsConstructor
public class DocumentStatusQueryRepository {

    private final EntityManager entityManager;

    // 추가 문제 생성을 뺀 가장 최근 시도 1건 + 대기·처리 중 시도 유무, 같은 실패 횟수 확인
    public Optional<LatestAttempt> findLatestInitialAttempt(long materialId) {
        List<?> rows = entityManager.createNativeQuery("""
                        SELECT a.stage_code, a.status_code, a.attempt_no,
                               a.applied_at IS NOT NULL AS applied, a.failure_code,
                               EXISTS (
                                   SELECT 1 FROM tbl_source_processing_attempt open_attempt
                                   WHERE open_attempt.source_id = a.source_id
                                     AND open_attempt.status_code IN ('PENDING', 'PROCESSING')
                                     AND (erd_metadata(open_attempt.validation_result)->>'purpose')
                                         IS DISTINCT FROM 'EXTRA_QUESTION'
                               ) AS has_open_attempt,
                               (
                                   SELECT count(*) FROM tbl_source_processing_attempt failed_attempt
                                   WHERE failed_attempt.source_id = a.source_id
                                     AND failed_attempt.stage_code = a.stage_code
                                     AND failed_attempt.status_code = 'FAILED'
                                     AND failed_attempt.failure_code = a.failure_code
                                     AND (erd_metadata(failed_attempt.validation_result)->>'purpose')
                                         IS DISTINCT FROM 'EXTRA_QUESTION'
                               ) AS same_failure_count
                        FROM tbl_member_material m
                        JOIN tbl_source_processing_attempt a ON a.source_id = m.source_id
                        WHERE m.material_id = :materialId
                          AND (erd_metadata(a.validation_result)->>'purpose') IS DISTINCT FROM 'EXTRA_QUESTION'
                        ORDER BY a.source_attempt_id DESC
                        LIMIT 1
                        """)
                .setParameter("materialId", materialId)
                .getResultList();
        if (rows.isEmpty()) {
            return Optional.empty();
        }

        Object[] row = (Object[]) rows.getFirst();
        return Optional.of(new LatestAttempt(
                SourceProcessingStage.valueOf((String) row[0]),
                SourceProcessingStatus.valueOf((String) row[1]),
                ((Number) row[2]).intValue(),
                (boolean) row[3],
                (String) row[4],
                (boolean) row[5],
                ((Number) row[6]).longValue()
        ));
    }

    // 원본의 소주제를 학습 순서대로
    public List<SubtopicRow> findSubtopics(long materialId) {
        List<?> rows = entityManager.createNativeQuery("""
                        SELECT s.subtopic_id, s.subtopic_title, s.sort_no
                        FROM tbl_member_material m
                        JOIN tbl_subtopic s ON s.source_id = m.source_id
                        WHERE m.material_id = :materialId
                        ORDER BY s.sort_no
                        """)
                .setParameter("materialId", materialId)
                .getResultList();

        return rows.stream()
                .map(Object[].class::cast)
                .map(row -> new SubtopicRow(
                        ((Number) row[0]).longValue(),
                        (String) row[1],
                        ((Number) row[2]).intValue()))
                .toList();
    }

    // 가장 최근에 등록된 시도 1건
    public record LatestAttempt(
            SourceProcessingStage stage,
            SourceProcessingStatus status,
            int attemptNo,
            // applied_at 기록 여부
            boolean applied,
            String failureCode,
            // 대기·처리 중 시도가 남았는지
            boolean hasOpenAttempt,
            // 같은 단계에서 같은 실패 코드로 실패한 횟수
            long sameFailureCount
    ) {
    }

    // DB 소주제 한 행. Service가 응답 Subtopic으로 바꾼다 (sortNo → position)
    public record SubtopicRow(long subtopicId, String title, int sortNo) {
    }
}
