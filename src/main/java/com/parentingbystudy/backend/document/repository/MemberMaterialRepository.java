package com.parentingbystudy.backend.document.repository;

import com.parentingbystudy.backend.document.entity.MemberMaterial;
import com.parentingbystudy.backend.document.entity.Source;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface MemberMaterialRepository extends JpaRepository<MemberMaterial, Long> {

    // 회원이 같은 공통 원본으로 등록한 과목을 조회한다. 삭제한 과목도 포함한다.
    Optional<MemberMaterial> findByMemberIdAndSource(Long memberId, Source source);

    // 회원이 보관 중인 과목 수를 센다. 삭제한 과목은 제외한다.
    long countByMemberIdAndRemovedAtIsNull(Long memberId);
}
