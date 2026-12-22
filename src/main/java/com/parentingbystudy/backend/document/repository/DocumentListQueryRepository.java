package com.parentingbystudy.backend.document.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import jakarta.persistence.EntityManager;

import java.util.List;

// 과목 목록 조회 쿼리 (DOC-API-001)
@Repository
@RequiredArgsConstructor
public class DocumentListQueryRepository {

    private final EntityManager entityManager;

    // 삭제하지 않은 과목을 등록순으로 (잠긴 과목 포함)
    public List<DocumentListRow> findActiveDocuments(long memberId) {
        List<?> rows = entityManager.createNativeQuery("""
                        SELECT m.material_id, m.material_name, m.quota_locked,
                               (SELECT COUNT(*)
                                FROM tbl_subtopic s
                                WHERE s.source_id = m.source_id) AS subtopic_count,
                               (SELECT COUNT(*)
                                FROM tbl_subject_progress p
                                JOIN tbl_chapter_unlock u ON u.progress_id = p.progress_id
                                WHERE p.material_id = m.material_id) AS unlocked_chapter_count
                        FROM tbl_member_material m
                        WHERE m.member_id = :memberId
                          AND m.removed_at IS NULL
                        ORDER BY m.registered_at, m.material_id
                        """)
                .setParameter("memberId", memberId)
                .getResultList();

        return rows.stream()
                .map(Object[].class::cast)
                .map(row -> new DocumentListRow(
                        ((Number) row[0]).longValue(),
                        (String) row[1],
                        (boolean) row[2],
                        ((Number) row[3]).intValue(),
                        ((Number) row[4]).intValue()))
                .toList();
    }

    // 과목 한 행 (DB 모양). 응답 변환은 Service가 한다
    public record DocumentListRow(
            long materialId,
            String materialName,
            boolean quotaLocked,
            // 원본의 소주제 수 (progress.total)
            int subtopicCount,
            // 공개된 장 수. 진도 행이 없으면 0 (progress.completed)
            int unlockedChapterCount
    ) {
    }
}
