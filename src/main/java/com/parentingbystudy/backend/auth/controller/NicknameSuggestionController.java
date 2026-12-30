package com.parentingbystudy.backend.auth.controller;

import com.parentingbystudy.backend.auth.dto.response.NicknameSuggestionResponse;
import com.parentingbystudy.backend.auth.service.NicknameSuggestionService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/auth")
@RequiredArgsConstructor
public class NicknameSuggestionController {

    private final NicknameSuggestionService service;

    @GetMapping("/nickname-suggestions")
    public NicknameSuggestionResponse getSuggestions() {
        return service.getSuggestions();
    }
}
