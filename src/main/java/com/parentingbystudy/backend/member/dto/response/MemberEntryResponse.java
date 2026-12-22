package com.parentingbystudy.backend.member.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

public record MemberEntryResponse(
        @JsonInclude(JsonInclude.Include.ALWAYS) String gameId,
        boolean endingSeen,
        boolean subscribed,
        NextScreen nextScreen,
        @JsonInclude(JsonInclude.Include.NON_NULL) Instant deleteScheduledAt
) {
    public enum NextScreen {
        WITHDRAWAL_PENDING,
        MAIN,
        CREATE_DAUGHTER,
        SUBSCRIPTION
    }
}
