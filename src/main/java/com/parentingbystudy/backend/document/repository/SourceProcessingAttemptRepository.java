package com.parentingbystudy.backend.document.repository;

import com.parentingbystudy.backend.document.entity.Source;
import com.parentingbystudy.backend.document.entity.SourceProcessingAttempt;
import com.parentingbystudy.backend.document.entity.SourceProcessingStage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

// 공통 학습 자료의 단계별 처리 시도 이력을 관리한다.
public interface SourceProcessingAttemptRepository extends JpaRepository<SourceProcessingAttempt, Long> {

    // 재시도 전 지연 콜백을 판별할 최신 시도를 조회한다.
    Optional<SourceProcessingAttempt> findFirstBySourceAndStageCodeOrderByAttemptNoDesc(
            Source source, SourceProcessingStage stageCode);
}
