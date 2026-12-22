package com.parentingbystudy.backend.auth.controller;

import com.parentingbystudy.backend.auth.dto.request.SignupRequest;
import com.parentingbystudy.backend.auth.dto.response.SignupResponse;
import com.parentingbystudy.backend.auth.service.AuthSignupService;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.GlobalExceptionHandler.ValidationCode;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/auth")
@RequiredArgsConstructor
public class AuthSignupController {

    private final AuthSignupService signupService;

    @PostMapping("/signup")
    @ValidationCode(ErrorCode.SIGNUP_INPUT_INVALID)
    public ResponseEntity<SignupResponse> signup(@Valid @RequestBody SignupRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(signupService.signup(request));
    }
}
