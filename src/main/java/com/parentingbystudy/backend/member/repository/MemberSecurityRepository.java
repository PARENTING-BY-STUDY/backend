package com.parentingbystudy.backend.member.repository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

@Repository
public class MemberSecurityRepository {

    private final EntityManager entityManager;

    public MemberSecurityRepository(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    public Optional<MemberAccount> findMember(long memberId) {
        List<?> rows = entityManager.createNativeQuery("""
                SELECT member_id, email, last_login_at FROM tbl_member WHERE member_id = :memberId
                """, Tuple.class)
                .setParameter("memberId", memberId)
                .getResultList();
        if (rows.isEmpty()) {
            return Optional.empty();
        }

        Tuple row = (Tuple) rows.getFirst();
        return Optional.of(new MemberAccount(row.get("member_id", Long.class),
                row.get("email", String.class), row.get("last_login_at", Instant.class)));
    }

    public void updateLastLogin(long memberId, Instant now) {
        entityManager.createNativeQuery("UPDATE tbl_member SET last_login_at = :now WHERE member_id = :memberId")
                .setParameter("now", now.atOffset(ZoneOffset.UTC))
                .setParameter("memberId", memberId)
                .executeUpdate();
    }

    public void updateFirstDailyActivity(long memberId, Instant now, Instant startOfDay) {
        entityManager.createNativeQuery("""
                UPDATE tbl_member SET last_login_at = :now
                WHERE member_id = :memberId AND (last_login_at IS NULL OR last_login_at < :startOfDay)
                """)
                .setParameter("now", now.atOffset(ZoneOffset.UTC))
                .setParameter("memberId", memberId)
                .setParameter("startOfDay", startOfDay.atOffset(ZoneOffset.UTC))
                .executeUpdate();
    }

    public boolean withdrawalPending(long memberId) {
        return Boolean.TRUE.equals(entityManager.createNativeQuery("""
                SELECT EXISTS(SELECT 1 FROM tbl_withdrawal WHERE member_id = :memberId AND cancelled_at IS NULL)
                """)
                .setParameter("memberId", memberId)
                .getSingleResult());
    }

    public record MemberAccount(long memberId, String email, Instant lastLoginAt) {
    }
}
