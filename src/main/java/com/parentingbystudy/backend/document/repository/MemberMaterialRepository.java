package com.parentingbystudy.backend.document.repository;

import com.parentingbystudy.backend.document.entity.MemberMaterial;
import com.parentingbystudy.backend.document.entity.Source;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface MemberMaterialRepository extends JpaRepository<MemberMaterial, Long> {

    // 회원별 자료 한도 잠금 (업로드·재시도 동시 요청 시 한 건씩 처리)
    @Query(value = "SELECT CAST(pg_advisory_xact_lock(hashtextextended(CONCAT('document-upload:', :memberId), 0)) AS text)",
            nativeQuery = true)
    String lockMember(@Param("memberId") long memberId);

    // 회원이 같은 공통 원본으로 등록한 과목을 조회한다. 삭제한 과목도 포함한다.
    Optional<MemberMaterial> findByMemberIdAndSource(Long memberId, Source source);

    // 삭제할 과목 잠금 (소주제 진입과 동시 처리 방지)
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<MemberMaterial> findForUpdateByMaterialIdAndMemberId(Long materialId, Long memberId);
    
    // 보관 한도에 포함되는 과목 수 조회 (삭제, 학습 완료, 처리 실패 제외)
    @Query(value = """
            SELECT COUNT(*)
            FROM tbl_member_material m
            WHERE m.member_id = :memberId
              AND m.removed_at IS NULL
              AND NOT EXISTS (
                  SELECT 1
                  FROM tbl_subject_progress p
                  WHERE p.material_id = m.material_id
                    AND p.completed_at IS NOT NULL
              )
              AND NOT EXISTS (
                  SELECT 1
                  FROM (
                      SELECT a.status_code, a.applied_at
                      FROM tbl_source_processing_attempt a
                      WHERE a.source_id = m.source_id
                        AND (erd_metadata(a.validation_result)->>'purpose') IS DISTINCT FROM 'EXTRA_QUESTION'
                      ORDER BY a.source_attempt_id DESC
                      LIMIT 1
                  ) latest
                  WHERE latest.status_code = 'FAILED'
                    AND latest.applied_at IS NOT NULL
              )
            """, nativeQuery = true)
    long countForLimit(long memberId);

    // 학습 완료 과목 여부 조회 (보관 한도 제외 대상)
    @Query(value = """
            SELECT EXISTS (
                SELECT 1
                FROM tbl_subject_progress p
                WHERE p.material_id = :materialId
                  AND p.completed_at IS NOT NULL
            )
            """, nativeQuery = true)
    boolean isLearningCompleted(long materialId);

    // 재구독 시 과목 잠금 해제
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE MemberMaterial m SET m.quotaLocked = false WHERE m.memberId = :memberId AND m.quotaLocked = true")
    void unlockAll(@Param("memberId") long memberId);
}
