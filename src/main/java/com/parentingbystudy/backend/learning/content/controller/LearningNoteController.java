package com.parentingbystudy.backend.learning.content.controller;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import com.parentingbystudy.backend.learning.content.dto.response.LearningNoteResponse;
import com.parentingbystudy.backend.learning.content.service.LearningNoteService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class LearningNoteController {

    private final LearningNoteService service;

    @GetMapping("/v1/games/{gameId}/subjects/{documentId}/note")
    public LearningNoteResponse read(@PathVariable long gameId, @PathVariable long documentId,
                                     @AuthenticationPrincipal MemberPrincipal member) {
        if (member == null) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED);
        }
        return service.read(member.memberId(), gameId, documentId);
    }
}
