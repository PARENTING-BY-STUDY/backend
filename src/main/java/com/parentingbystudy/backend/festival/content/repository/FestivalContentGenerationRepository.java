package com.parentingbystudy.backend.festival.content.repository;

import com.parentingbystudy.backend.festival.content.service.FestivalContentTarget;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

// 문제 생성 대상·출제 범위 조회와 원문 근거 연결 저장 (AI-API-004, FES-007)
@Repository
@RequiredArgsConstructor
public class FestivalContentGenerationRepository {

    private final JdbcClient jdbcClient;

    // 생성 중 서버가 재시작돼도 이어서 처리하도록 PENDING과 PROCESSING을 모두 조회한다.
    public List<FestivalContentTarget> findTargets() {
        return jdbcClient.sql("""
                        SELECT f.festival_id, f.daughter_id, f.game_year, f.event_kind, m.match_id
                          FROM tbl_festival f
                          JOIN tbl_festival_entrant e ON e.festival_id = f.festival_id AND e.opponent_id IS NULL
                          JOIN tbl_festival_match_side s ON s.entrant_id = e.entrant_id
                          JOIN tbl_festival_match m ON m.match_id = s.match_id AND m.match_state = 'IN_PROGRESS'
                         WHERE f.festival_state = 'IN_PROGRESS'
                           AND f.content_state IN ('PENDING', 'PROCESSING')
                         ORDER BY f.festival_id
                        """)
                .query((rs, rowNum) -> new FestivalContentTarget(
                        rs.getLong("festival_id"),
                        rs.getLong("daughter_id"),
                        rs.getInt("game_year"),
                        FestivalEventKind.valueOf(rs.getString("event_kind")),
                        rs.getLong("match_id")
                ))
                .list();
    }

    // 전년도 수확제 다음 달부터 올해 수확제 달까지 완료한 행동칸의 소주제를 학습한 순서로 조회한다. (FES-001)
    public List<Long> findLearnedSubtopicIds(long daughterId, int gameYear, int festivalMonth) {
        return jdbcClient.sql("""
                        SELECT s.subtopic_id
                          FROM tbl_action_slot s
                          JOIN tbl_month_plan p ON p.month_plan_id = s.month_plan_id
                         WHERE p.daughter_id = :daughterId
                           AND s.status_code = 'COMPLETED'
                           AND s.subtopic_id IS NOT NULL
                           AND ((p.game_year = :gameYear AND p.game_month <= :festivalMonth)
                                OR (p.game_year = :gameYear - 1 AND p.game_month > :festivalMonth))
                         GROUP BY s.subtopic_id
                         ORDER BY MIN(p.game_year * 100 + p.game_month), s.subtopic_id
                        """)
                .param("daughterId", daughterId)
                .param("gameYear", gameYear)
                .param("festivalMonth", festivalMonth)
                .query(Long.class)
                .list();
    }

    // 학습 이력이 없을 때 사용할, 가장 먼저 올린 자료의 첫 소주제를 조회한다. (FES-007)
    public Optional<Long> findFirstUploadedSubtopicId(long daughterId) {
        return jdbcClient.sql("""
                        SELECT s.subtopic_id
                          FROM tbl_daughter d
                          JOIN tbl_member_material m ON m.member_id = d.member_id AND m.removed_at IS NULL
                          JOIN tbl_subtopic s ON s.source_id = m.source_id
                         WHERE d.daughter_id = :daughterId
                         ORDER BY m.registered_at, m.material_id, s.sort_no, s.subtopic_id
                         LIMIT 1
                        """)
                .param("daughterId", daughterId)
                .query(Long.class)
                .optional();
    }

    // 원문 위치를 근거로 쓰는 소주제를 출제 범위 안에서 조회한다.
    public Map<Long, Set<Long>> findSubtopicIdsByLocator(Collection<Long> locatorIds, List<Long> subtopicIds) {
        Map<Long, Set<Long>> subtopicIdsByLocator = new HashMap<>();
        jdbcClient.sql("""
                        SELECT ne.locator_id, nb.subtopic_id
                          FROM tbl_note_block_evidence ne
                          JOIN tbl_note_block nb ON nb.block_id = ne.block_id
                         WHERE ne.locator_id IN (:locatorIds) AND nb.subtopic_id IN (:subtopicIds)
                        UNION
                        SELECT qe.locator_id, q.subtopic_id
                          FROM tbl_question_evidence qe
                          JOIN tbl_question q ON q.question_id = qe.question_id
                         WHERE qe.locator_id IN (:locatorIds) AND q.subtopic_id IN (:subtopicIds)
                        """)
                .param("locatorIds", locatorIds)
                .param("subtopicIds", subtopicIds)
                .query(rs -> {
                    subtopicIdsByLocator
                            .computeIfAbsent(rs.getLong("locator_id"), key -> new HashSet<>())
                            .add(rs.getLong("subtopic_id"));
                });
        return subtopicIdsByLocator;
    }

    public void saveQuestionEvidence(long questionId, long locatorId) {
        jdbcClient.sql("""
                        INSERT INTO tbl_festival_question_evidence (festival_question_id, locator_id)
                        VALUES (:questionId, :locatorId)
                        """)
                .param("questionId", questionId)
                .param("locatorId", locatorId)
                .update();
    }

    public void savePartEvidence(long partId, long locatorId) {
        jdbcClient.sql("""
                        INSERT INTO tbl_festival_part_evidence (part_id, locator_id)
                        VALUES (:partId, :locatorId)
                        """)
                .param("partId", partId)
                .param("locatorId", locatorId)
                .update();
    }
}
