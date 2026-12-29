package com.parentingbystudy.backend.auth.repository;

import com.parentingbystudy.backend.auth.entity.Session;
import com.parentingbystudy.backend.auth.entity.SessionRevocationReason;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface SessionRepository extends JpaRepository<Session, Long> {

    // 회원 정산 트랜잭션과 별도의 회원별 세션 잠금을 사용한다.
    @Query(value = "SELECT CAST(pg_advisory_xact_lock(hashtextextended(CONCAT('auth-session:', :memberId), 0)) AS text)",
            nativeQuery = true)
    String lockMemberSessions(@Param("memberId") long memberId);

    Optional<Session> findByMemberIdAndJti(long memberId, UUID jti);

    Optional<Session> findFirstByMemberIdOrderByIssuedAtDescSessionIdDesc(long memberId);

    @Modifying
    @Query("""
            UPDATE Session s SET s.revokedAt = :now, s.revokedReason = :reason
            WHERE s.memberId = :memberId AND s.revokedAt IS NULL AND s.lastActivityAt <= :idleCutoff
            """)
    void expireIdleSessions(@Param("memberId") long memberId, @Param("idleCutoff") Instant idleCutoff,
                            @Param("now") Instant now, @Param("reason") SessionRevocationReason reason);

    @Modifying
    @Query("""
            UPDATE Session s SET s.revokedAt = :now, s.revokedReason = :reason
            WHERE s.memberId = :memberId AND s.revokedAt IS NULL
            """)
    void revokeActiveSessions(@Param("memberId") long memberId, @Param("reason") SessionRevocationReason reason,
                              @Param("now") Instant now);

    @Modifying
    @Query("""
            UPDATE Session s SET s.revokedAt = :now, s.revokedReason = :reason
            WHERE s.memberId = :memberId AND s.jti = :jti AND s.revokedAt IS NULL
            """)
    void revoke(@Param("memberId") long memberId, @Param("jti") UUID jti,
                @Param("reason") SessionRevocationReason reason, @Param("now") Instant now);

    @Modifying
    @Query("""
            UPDATE Session s SET s.lastActivityAt = :now
            WHERE s.memberId = :memberId AND s.jti = :jti
            AND s.revokedAt IS NULL AND s.lastActivityAt < :now
            """)
    void touch(@Param("memberId") long memberId, @Param("jti") UUID jti, @Param("now") Instant now);
}
