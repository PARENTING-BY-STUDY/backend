package com.parentingbystudy.backend.subscription.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

import java.time.Instant;

// 회원의 유료 구독 기간
@Getter
@Entity
@Table(name = "tbl_subscription_period")
public class SubscriptionPeriod {

    // 구독 기간 ID
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "subscription_period_id")
    private Long subscriptionPeriodId;

    // 구독한 회원 ID
    @Column(name = "member_id", nullable = false, updatable = false)
    private Long memberId;

    // 구독 시작 시각
    @Column(name = "starts_at", nullable = false, updatable = false)
    private Instant startsAt;

    // 구독 종료 시각 (이 시각부터 만료)
    @Column(name = "ends_at", nullable = false, updatable = false)
    private Instant endsAt;

    protected SubscriptionPeriod() {
    }

    // 구독 기간 생성
    public SubscriptionPeriod(Long memberId, Instant startsAt, Instant endsAt) {
        if (memberId == null || memberId <= 0) {
            throw new IllegalArgumentException("회원 번호는 양수여야 합니다.");
        }

        if (startsAt == null || endsAt == null) {
            throw new IllegalArgumentException("구독 시작 시각과 종료 시각은 필수입니다.");
        }

        if (!endsAt.isAfter(startsAt)) {
            throw new IllegalArgumentException("구독 종료 시각은 시작 시각 이후여야 합니다.");
        }
        this.memberId = memberId;
        this.startsAt = startsAt;
        this.endsAt = endsAt;
    }

}
