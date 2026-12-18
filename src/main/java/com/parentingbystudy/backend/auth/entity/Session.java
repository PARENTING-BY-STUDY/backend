package com.parentingbystudy.backend.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

import java.time.Instant;
import java.util.UUID;

@Getter
@Entity
@Table(name = "tbl_session")
public class Session {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "session_id")
    private Long sessionId;

    @Column(name = "member_id", nullable = false)
    private long memberId;

    @Column(nullable = false, unique = true)
    private UUID jti;

    @Column(name = "issued_at", nullable = false)
    private Instant issuedAt;

    @Column(name = "last_activity_at", nullable = false)
    private Instant lastActivityAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "revoked_reason", length = 24)
    private SessionRevocationReason revokedReason;

    protected Session() {
    }

    public Session(long memberId, UUID jti, Instant issuedAt) {
        this.memberId = memberId;
        this.jti = jti;
        this.issuedAt = issuedAt;
        this.lastActivityAt = issuedAt;
    }

    public boolean isRevoked() {
        return revokedAt != null;
    }
}
