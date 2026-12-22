package com.parentingbystudy.backend.document.repository;

import com.parentingbystudy.backend.document.entity.SourceProcessingAttempt;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import java.time.Instant;
import java.util.List;

// 업로드 저장소에 없는 결과 반영과 단계 예약만 담당한다. (DOC-API-004)
public interface DocumentAiFallbackRepository extends Repository<SourceProcessingAttempt, Long> {

    // 콜백과 재확인 배치가 같은 원본을 처리하면 먼저 잠근 쪽의 예약이 끝난 뒤 최신 이력을 읽는다.
    @Query(value = """
            SELECT s.source_id FROM tbl_source s
            JOIN tbl_source_processing_attempt a ON a.source_id = s.source_id
            WHERE a.source_attempt_id = :attemptId
            FOR UPDATE OF s, a
            """, nativeQuery = true)
    Long lockSourceForAttempt(long attemptId);

    // 추가 출제는 자료 생성과 단계 코드를 공유하지만 별도 요청이므로 진행 상태에서 제외한다.
    @Query(value = """
            SELECT DISTINCT ON (stage_code) source_attempt_id
            FROM tbl_source_processing_attempt
            WHERE source_id = :sourceId
              AND (erd_metadata(validation_result)->>'purpose') IS DISTINCT FROM 'EXTRA_QUESTION'
            ORDER BY stage_code, attempt_no DESC
            """, nativeQuery = true)
    List<Long> findLatestAttemptIds(long sourceId);

    // 순번에는 추가 출제도 포함되므로 자료 생성의 재시도 한도는 실제 자료 처리 건수로 계산한다.
    @Query(value = """
            SELECT count(*) FROM tbl_source_processing_attempt
            WHERE source_id = :sourceId AND stage_code = :stage
              AND (erd_metadata(validation_result)->>'purpose') IS DISTINCT FROM 'EXTRA_QUESTION'
            """, nativeQuery = true)
    long countStageAttempts(long sourceId, String stage);

    // AI 서버가 기록한 검증 결과와 실패 사유는 보존하고 반영 시각만 갱신한다.
    @Modifying
    @Query(value = """
            UPDATE tbl_source_processing_attempt
            SET applied_at = greatest(:now, finished_at)
            WHERE source_attempt_id = :attemptId AND applied_at IS NULL
              AND status_code IN ('COMPLETED', 'FAILED') AND finished_at IS NOT NULL
            """, nativeQuery = true)
    int markApplied(long attemptId, Instant now);

    // 순번은 추가 출제까지 포함해 원본·단계별로 유일해야 한다. 기존 팩터리는 색인 대기만 지원한다.
    @Modifying
    @Query(value = """
            INSERT INTO tbl_source_processing_attempt
                (source_id, stage_code, attempt_no, status_code, started_at)
            SELECT :sourceId, :stage, coalesce(max(attempt_no), 0) + 1, 'PENDING', :now
            FROM tbl_source_processing_attempt
            WHERE source_id = :sourceId AND stage_code = :stage
            """, nativeQuery = true)
    void enqueue(long sourceId, String stage, Instant now);
}
