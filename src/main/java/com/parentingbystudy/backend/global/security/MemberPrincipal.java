package com.parentingbystudy.backend.global.security;

import java.security.Principal;

public record MemberPrincipal(long memberId, String email) implements Principal {

    @Override
    public String getName() {
        return Long.toString(memberId);
    }
}
