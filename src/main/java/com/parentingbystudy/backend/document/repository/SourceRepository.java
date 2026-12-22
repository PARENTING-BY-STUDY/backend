package com.parentingbystudy.backend.document.repository;

import com.parentingbystudy.backend.document.entity.Source;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface SourceRepository extends JpaRepository<Source, Long> {

    // 같은 해시로 등록된 공통 원본을 조회한다.
    Optional<Source> findByContentHash(String contentHash);
}
