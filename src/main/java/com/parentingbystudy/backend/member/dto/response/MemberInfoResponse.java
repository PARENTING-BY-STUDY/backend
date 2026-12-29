package com.parentingbystudy.backend.member.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.OffsetDateTime;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record MemberInfoResponse(String email, String nickname, Plan plan, OffsetDateTime subscriptionEndsAt) {

    public enum Plan {
        FREE,
        SUBSCRIBED
    }
}
