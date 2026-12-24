package com.parentingbystudy.backend.document.repository;

import com.parentingbystudy.backend.document.entity.Source;
import com.parentingbystudy.backend.document.entity.SourceProcessingAttempt;
import com.parentingbystudy.backend.document.entity.SourceProcessingStage;
import com.parentingbystudy.backend.document.entity.SourceProcessingStatus;
import org.springframework.data.jpa.repository.JpaRepository;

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
}
