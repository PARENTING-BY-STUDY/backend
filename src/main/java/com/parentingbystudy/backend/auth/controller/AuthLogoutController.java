package com.parentingbystudy.backend.auth.controller;

import com.parentingbystudy.backend.auth.service.SessionService;
import com.parentingbystudy.backend.global.security.BearerToken;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/auth")
@RequiredArgsConstructor
public class AuthLogoutController {

    private final SessionService sessionService;

    @PostMapping("/logout")
    public void logout(@RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        sessionService.logout(BearerToken.optional(authorization));
    }
}
