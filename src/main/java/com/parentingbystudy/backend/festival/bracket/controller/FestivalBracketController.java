package com.parentingbystudy.backend.festival.bracket.controller;

import com.parentingbystudy.backend.festival.bracket.dto.response.FestivalBracketResponse;
import com.parentingbystudy.backend.festival.bracket.service.FestivalBracketQueryService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/games/{gameId}/years/{year}/festival")
public class FestivalBracketController {

    private final FestivalBracketQueryService festivalBracketQueryService;

    @GetMapping("/bracket")
    public FestivalBracketResponse getFestivalBracket(
            @PathVariable Long gameId,
            @PathVariable int year,
            @AuthenticationPrincipal MemberPrincipal principal
    ) {
        if (principal == null) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED);
        }
        return festivalBracketQueryService.getFestivalBracket(principal.memberId(), gameId, year);
    }
}
