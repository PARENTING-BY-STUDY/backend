package com.parentingbystudy.backend.document.repository;

import com.parentingbystudy.backend.document.entity.Source;
import com.parentingbystudy.backend.document.entity.SourceProcessingAttempt;
import com.parentingbystudy.backend.document.entity.SourceProcessingStage;
import com.parentingbystudy.backend.document.entity.SourceProcessingStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

// 학습 자료의 단계별 처리 기록(대기·처리 중·완료·실패) 조회·저장
public interface SourceProcessingAttemptRepository extends JpaRepository<SourceProcessingAttempt, Long> {

    // 자료의 특정 단계(색인, 커리큘럼 등)에서 가장 최근 처리 기록 1건
    Optional<SourceProcessingAttempt> findFirstBySourceAndStageCodeOrderByAttemptNoDesc(
            Source source, SourceProcessingStage stageCode);

    // 특정 단계와 상태(대기, 실패 등)의 처리 기록 목록 (먼저 등록된 순)
    List<SourceProcessingAttempt> findByStageCodeAndStatusCodeOrderBySourceAttemptId(
            SourceProcessingStage stageCode, SourceProcessingStatus statusCode);

    // 특정 단계와 상태의 작업 목록 (추가 출제 제외, 먼저 등록된 순)
    @Query(value = """
            SELECT * FROM tbl_source_processing_attempt
            WHERE stage_code = :stage AND status_code = :status
              AND (erd_metadata(validation_result)->>'purpose') IS DISTINCT FROM 'EXTRA_QUESTION'
            ORDER BY source_attempt_id
            """, nativeQuery = true)
    List<SourceProcessingAttempt> findWithoutExtraQuestion(String stage, String status);

    // 미반영 처리 결과의 작업 ID 목록 (추가 출제 제외)
    // 추가 출제 여부(purpose)가 JSON 값으로 네이티브 쿼리 사용
    @Query(value = """
            SELECT source_attempt_id FROM tbl_source_processing_attempt
            WHERE stage_code IN ('INDEXING', 'CONCEPT_EXTRACTION', 'CONTENT_GENERATION')
              AND status_code IN ('COMPLETED', 'FAILED') AND applied_at IS NULL
              AND (erd_metadata(validation_result)->>'purpose') IS DISTINCT FROM 'EXTRA_QUESTION'
            ORDER BY source_attempt_id
            """, nativeQuery = true)
    List<Long> findUnappliedIds();
}
