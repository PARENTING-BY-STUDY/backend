package com.parentingbystudy.backend.auth.controller;

import com.parentingbystudy.backend.auth.dto.request.LoginRequest;
import com.parentingbystudy.backend.auth.dto.response.LoginResponse;
import com.parentingbystudy.backend.auth.service.AuthLoginService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/auth")
@RequiredArgsConstructor
public class AuthLoginController {

    private final AuthLoginService loginService;

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        return loginService.login(request);
    }
}
