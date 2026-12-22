package com.parentingbystudy.backend.document.repository;

import com.parentingbystudy.backend.document.entity.SourceProcessingAttempt;
import org.springframework.data.jpa.repository.JpaRepository;

// 공통 학습 자료의 단계별 처리 시도 이력을 관리한다.
public interface SourceProcessingAttemptRepository extends JpaRepository<SourceProcessingAttempt, Long> {
}
