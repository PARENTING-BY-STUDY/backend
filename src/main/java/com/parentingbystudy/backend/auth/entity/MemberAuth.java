package com.parentingbystudy.backend.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

import java.time.Instant;

@Getter
@Entity
@Table(name = "tbl_member_auth")
public class MemberAuth {

    @Id
    @Column(name = "member_id")
    private Long memberId;

    @Column(name = "password_hash", columnDefinition = "text")
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "login_provider", nullable = false, length = 24)
    private LoginProvider loginProvider;

    @Column(name = "provider_subject", columnDefinition = "text")
    private String providerSubject;

    @Column(name = "failure_count", nullable = false)
    private int failureCount;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    protected MemberAuth() {
    }

    public static MemberAuth createEmailAuth(long memberId, String passwordHash) {
        MemberAuth auth = new MemberAuth();
        auth.memberId = memberId;
        auth.passwordHash = passwordHash;
        auth.loginProvider = LoginProvider.EMAIL;
        return auth;
    }

    public boolean isLockedAt(Instant now) {
        return lockedUntil != null && now.isBefore(lockedUntil);
    }

    public boolean recordLoginFailure(int failureLimit, Instant unlockAt) {
        failureCount++;
        if (failureCount >= failureLimit) {
            lockedUntil = unlockAt;
            return true;
        }
        return false;
    }

    public void resetLoginFailures() {
        failureCount = 0;
        lockedUntil = null;
    }
}
