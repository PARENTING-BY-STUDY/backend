package com.parentingbystudy.backend.subscription.repository;

import com.parentingbystudy.backend.subscription.entity.SubscriptionPeriod;
import org.springframework.data.jpa.repository.JpaRepository;

// 구독 기간 저장
public interface SubscriptionPeriodRepository extends JpaRepository<SubscriptionPeriod, Long> {
}
