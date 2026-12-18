package com.parentingbystudy.backend.festival.core.controller;

import com.parentingbystudy.backend.festival.core.dto.response.FestivalEventsResponse;
import com.parentingbystudy.backend.festival.core.service.FestivalApiException;
import com.parentingbystudy.backend.festival.core.service.FestivalErrorCode;
import com.parentingbystudy.backend.festival.core.service.FestivalEventQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/games/{gameId}/years/{year}/festival")
public class FestivalEventController {

    private final FestivalEventQueryService festivalEventQueryService;

    @GetMapping("/events")
    public FestivalEventsResponse getFestivalEvents(
            @PathVariable Long gameId,
            @PathVariable int year,
            Authentication authentication
    ) {
        Long memberId = extractMemberId(authentication);
        return festivalEventQueryService.getFestivalEvents(memberId, gameId, year);
    }

    // AUTH-API-007 머지 전에도 미인증 요청을 401 AUTHENTICATION_REQUIRED로 차단하기 위한 회원 ID 추출
    private Long extractMemberId(Authentication authentication) {
        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            throw new FestivalApiException(FestivalErrorCode.AUTHENTICATION_REQUIRED);
        }

        Object principal = authentication.getPrincipal();
        if (principal instanceof Long memberId) {
            return memberId;
        }

        try {
            return Long.parseLong(authentication.getName());
        } catch (NumberFormatException ex) {
            throw new FestivalApiException(FestivalErrorCode.AUTHENTICATION_REQUIRED);
        }
    }
}
