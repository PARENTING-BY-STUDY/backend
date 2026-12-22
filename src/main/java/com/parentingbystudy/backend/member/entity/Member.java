package com.parentingbystudy.backend.member.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

import java.time.Instant;

@Getter
@Entity
@Table(name = "tbl_member")
public class Member {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "member_id")
    private Long memberId;

    @Column(unique = true, columnDefinition = "text")
    private String email;

    @Column(nullable = false, unique = true, length = 16)
    private String nickname;

    @Column(name = "joined_at", nullable = false)
    private Instant joinedAt;

    @Column(name = "terms_agreed_at", nullable = false)
    private Instant termsAgreedAt;

    @Column(name = "privacy_agreed_at", nullable = false)
    private Instant privacyAgreedAt;

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    @Column(name = "first_ending_at")
    private Instant firstEndingAt;

    @Column(name = "shield_auto_enabled", nullable = false)
    private boolean shieldAutoEnabled;

    @Column(name = "subtopic_auto_enabled", nullable = false)
    private boolean subtopicAutoEnabled;

    @Column(name = "free_hint_next_reset_at", nullable = false)
    private Instant freeHintNextResetAt;

    @Column(name = "free_hints_used_in_cycle", nullable = false)
    private short freeHintsUsedInCycle;

    @Column(name = "gold_balance", nullable = false)
    private int goldBalance;

    protected Member() {
    }
}
