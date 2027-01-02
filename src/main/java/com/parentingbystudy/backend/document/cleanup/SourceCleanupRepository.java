package com.parentingbystudy.backend.document.cleanup;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

// 원본 정리 작업 저장·조회 (DOC-API-002)
@Repository
@RequiredArgsConstructor
public class SourceCleanupRepository {

    private final JdbcClient jdbcClient;

    // 1. 마지막 보유자 삭제 시 정리 예약 (프리셋 제외)
    public void registerIfUnowned(long sourceId, Instant now) {
        jdbcClient.sql("""
                        INSERT INTO tbl_source_cleanup (source_id, target_type, target_key, created_at)
                        SELECT s.source_id, 'FILE', s.original_storage_key, :now
                        FROM tbl_source s
                        WHERE s.source_id = :sourceId
                          AND s.original_storage_key IS NOT NULL
                          AND NOT EXISTS (SELECT 1 FROM tbl_member_material m
                                          WHERE m.source_id = s.source_id AND m.removed_at IS NULL)
                          AND NOT EXISTS (SELECT 1 FROM tbl_source_preset p WHERE p.source_id = s.source_id)
                        ON CONFLICT (source_id, target_type, target_key)
                        DO UPDATE SET status_code = 'PENDING', retry_count = 0, failure_reason = NULL,
                                      created_at = EXCLUDED.created_at
                        """)
                .param("sourceId", sourceId)
                .param("now", now.atOffset(ZoneOffset.UTC))
                .update();
    }

    // 2. 7일 안에 재업로드 시 정리 취소 (취소한 작업이 있을 시 true)
    public boolean cancel(long sourceId) {
        return jdbcClient.sql("""
                        UPDATE tbl_source_cleanup
                        SET status_code = 'CANCELLED'
                        WHERE source_id = :sourceId AND target_type = 'FILE' AND status_code IN ('PENDING', 'FAILED')
                        """)
                .param("sourceId", sourceId)
                .update() > 0;
    }

    // 3. 정리할 작업 조회 (삭제 후 7일 경과, 올해 수확제에 출제할 자료 제외)
    public List<CleanupTarget> findRunnable(Instant registeredBefore) {
        return jdbcClient.sql("""
                        SELECT c.cleanup_id, c.source_id, c.target_key
                        FROM tbl_source_cleanup c
                        WHERE c.target_type = 'FILE' AND c.status_code = 'PENDING'
                          AND c.created_at <= :registeredBefore
                          -- 11월부터는 다음 해 수확제의 출제 범위
                          AND NOT EXISTS (
                              SELECT 1
                              FROM tbl_subtopic t
                              JOIN tbl_action_slot s ON s.subtopic_id = t.subtopic_id AND s.status_code = 'COMPLETED'
                              JOIN tbl_month_plan p ON p.month_plan_id = s.month_plan_id
                              JOIN tbl_daughter d ON d.daughter_id = p.daughter_id AND d.lifecycle_state <> 'ENDED'
                              WHERE t.source_id = c.source_id
                                AND p.game_year + CASE WHEN p.game_month > 10 THEN 1 ELSE 0 END
                                    = d.current_game_year + CASE WHEN d.current_game_month > 10 THEN 1 ELSE 0 END)
                        ORDER BY c.cleanup_id
                        """)
                .param("registeredBefore", registeredBefore.atOffset(ZoneOffset.UTC))
                .query(CleanupTarget.class)
                .list();
    }

    // 4. 파일 삭제 직전 취소 여부 재확인
    public boolean isPending(long cleanupId) {
        return jdbcClient.sql("""
                        SELECT EXISTS (SELECT 1 FROM tbl_source_cleanup
                                       WHERE cleanup_id = :cleanupId AND status_code = 'PENDING')
                        """)
                .param("cleanupId", cleanupId)
                .query(Boolean.class)
                .single();
    }

    // 5. 본문 조각·임베딩, 문제은행 삭제 (보관 노트와 학습 기록은 유지)
    public void deleteContent(long sourceId) {
        jdbcClient.sql("""
                        DELETE FROM tbl_source_chunk c
                        USING tbl_source_locator l
                        WHERE l.locator_id = c.locator_id AND l.source_id = :sourceId
                        """)
                .param("sourceId", sourceId)
                .update();
        jdbcClient.sql("""
                        DELETE FROM tbl_question q
                        USING tbl_subtopic s
                        WHERE s.subtopic_id = q.subtopic_id AND s.source_id = :sourceId
                        """)
                .param("sourceId", sourceId)
                .update();
    }

    // 6. 파일 삭제 후 해시 변경 (같은 파일을 새 자료로 등록하기 위함)
    public void detach(long sourceId) {
        jdbcClient.sql("""
                        UPDATE tbl_source
                        SET original_storage_key = NULL,
                            content_hash = encode(sha256(convert_to(content_hash || ':' || source_id, 'UTF8')), 'hex')
                        WHERE source_id = :sourceId
                        """)
                .param("sourceId", sourceId)
                .update();
    }

    // 7. 정리 완료 기록
    public void complete(long cleanupId) {
        jdbcClient.sql("UPDATE tbl_source_cleanup SET status_code = 'COMPLETED' WHERE cleanup_id = :cleanupId")
                .param("cleanupId", cleanupId)
                .update();
    }

    // 8. 그래프 삭제 예약
    public void registerGraph(long sourceId, Instant now) {
        jdbcClient.sql("""
                        INSERT INTO tbl_source_cleanup (source_id, target_type, target_key, created_at)
                        VALUES (:sourceId, 'GRAPH', :targetKey, :now)
                        """)
                .param("sourceId", sourceId)
                .param("targetKey", String.valueOf(sourceId))
                .param("now", now.atOffset(ZoneOffset.UTC))
                .update();
    }

    // 9. 예약된 그래프 삭제 작업 조회
    public List<CleanupTarget> findPendingGraphs() {
        return jdbcClient.sql("""
                        SELECT cleanup_id, source_id, target_key
                        FROM tbl_source_cleanup
                        WHERE target_type = 'GRAPH' AND status_code = 'PENDING'
                        ORDER BY cleanup_id
                        """)
                .query(CleanupTarget.class)
                .list();
    }

    // 10. 정리 실패 기록 (최대 횟수 도달 시 FAILED)
    public void recordFailure(long cleanupId, String reason, int maxRetries) {
        jdbcClient.sql("""
                        UPDATE tbl_source_cleanup
                        SET retry_count = retry_count + 1,
                            failure_reason = :reason,
                            status_code = CASE WHEN retry_count + 1 >= :maxRetries THEN 'FAILED' ELSE 'PENDING' END
                        WHERE cleanup_id = :cleanupId AND status_code = 'PENDING'
                        """)
                .param("cleanupId", cleanupId)
                .param("reason", reason)
                .param("maxRetries", maxRetries)
                .update();
    }

    // 정리할 원본 파일 또는 그래프
    public record CleanupTarget(long cleanupId, long sourceId, String targetKey) {
    }
}
