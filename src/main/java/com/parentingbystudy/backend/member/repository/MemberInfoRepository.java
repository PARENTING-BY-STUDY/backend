package com.parentingbystudy.backend.member.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class MemberInfoRepository {

    private final JdbcClient jdbc;

    public Optional<MemberInfo> findByMemberId(long memberId, Instant now) {
        // 회원별 구독 기간은 겹치지 않으므로 현재 시각에 유효한 행은 최대 한 건이다. (AUTH-API-009)
        return jdbc.sql("""
                        SELECT member.email, member.nickname, subscription.ends_at
                        FROM tbl_member member
                        LEFT JOIN tbl_subscription_period subscription
                            ON subscription.member_id = member.member_id
                           AND subscription.starts_at <= :now AND subscription.ends_at > :now
                        WHERE member.member_id = :memberId
                        """)
                .param("memberId", memberId)
                .param("now", now.atOffset(ZoneOffset.UTC))
                .query((row, rowNumber) -> new MemberInfo(
                        row.getString("email"),
                        row.getString("nickname"),
                        row.getObject("ends_at", OffsetDateTime.class)))
                .optional();
    }

    public record MemberInfo(String email, String nickname, OffsetDateTime subscriptionEndsAt) {
    }
}
