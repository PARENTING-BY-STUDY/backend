package com.parentingbystudy.backend.ending.controller;

import com.parentingbystudy.backend.ending.dto.response.EndingResultResponse;
import com.parentingbystudy.backend.ending.service.EndingQueryService;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// 엔딩 결과 조회 (END-API-002)
@RestController
@RequestMapping("/v1/games/{gameId}/ending")
@RequiredArgsConstructor
public class EndingController {

    private final EndingQueryService endingQueryService;

    @GetMapping
    public EndingResultResponse getEnding(@AuthenticationPrincipal MemberPrincipal member,
                                          @PathVariable long gameId) {
        return endingQueryService.getEnding(member.memberId(), gameId);
    }
}