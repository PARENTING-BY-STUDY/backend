package com.parentingbystudy.backend.document.repository;

import com.parentingbystudy.backend.document.entity.Source;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.Optional;

public interface SourceRepository extends JpaRepository<Source, Long> {

    // 같은 해시로 등록된 공통 원본을 조회한다.
    Optional<Source> findByContentHash(String contentHash);

    // 결과 반영과 재시도가 같은 자료를 동시에 처리하지 않도록 잠근다.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Source> findForUpdateBySourceId(Long sourceId);

    // 업로드와 원본 정리가 동시에 실행되지 않도록 잠근다.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Source> findForUpdateByContentHash(String contentHash);
}
