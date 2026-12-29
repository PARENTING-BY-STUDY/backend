package com.parentingbystudy.backend.member.repository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class MemberEntryRepository {

    private final EntityManager entityManager;

    public Optional<EntryState> findByMemberId(long memberId, Instant now) {
        // 진입 분기에 필요한 여러 테이블의 상태를 한 번에 조회한다. (AUTH-API-006)
        List<?> rows = entityManager.createNativeQuery("""
                        SELECT active.daughter_id AS game_id,
                               EXISTS (
                                   SELECT 1
                                   FROM tbl_daughter_ending ending
                                   JOIN tbl_daughter daughter ON daughter.daughter_id = ending.daughter_id
                                   WHERE daughter.member_id = member.member_id
                               ) AS ending_seen,
                               member.first_ending_at IS NOT NULL AS first_ending_recorded,
                               EXISTS (
                                   SELECT 1
                                   FROM tbl_subscription_period subscription
                                   WHERE subscription.member_id = member.member_id
                                     AND subscription.starts_at <= :now AND subscription.ends_at > :now
                               ) AS subscribed,
                               withdrawal.purge_not_before AS delete_scheduled_at
                        FROM tbl_member member
                        LEFT JOIN tbl_daughter active
                            ON active.member_id = member.member_id
                           AND active.lifecycle_state IN ('RAISING', 'RUNAWAY')
                        LEFT JOIN tbl_withdrawal withdrawal
                            ON withdrawal.member_id = member.member_id
                           AND withdrawal.cancelled_at IS NULL
                        WHERE member.member_id = :memberId
                        """, Tuple.class)
                .setParameter("memberId", memberId)
                .setParameter("now", now.atOffset(ZoneOffset.UTC))
                .getResultList();

        if (rows.isEmpty()) {
            return Optional.empty();
        }

        Tuple row = (Tuple) rows.getFirst();
        Instant deleteScheduledAt = row.get("delete_scheduled_at", Instant.class);
        return Optional.of(new EntryState(
                row.get("game_id", Long.class),
                row.get("ending_seen", Boolean.class),
                row.get("first_ending_recorded", Boolean.class),
                row.get("subscribed", Boolean.class),
                deleteScheduledAt
        ));
    }

    // 회원의 최초 엔딩 시각이 비어 있는 경우에만 기록한다. (END-API-001)
    public void recordFirstEndingIfAbsent(long memberId, Instant judgedAt) {
        entityManager.createNativeQuery("""
                        UPDATE tbl_member
                        SET first_ending_at = :judgedAt
                        WHERE member_id = :memberId
                          AND first_ending_at IS NULL
                        """)
                .setParameter("memberId", memberId)
                .setParameter("judgedAt", judgedAt.atOffset(ZoneOffset.UTC))
                .executeUpdate();
    }

    public record EntryState(Long gameId, boolean endingSeen, boolean firstEndingRecorded,
                             boolean subscribed, Instant deleteScheduledAt) {
    }
}
