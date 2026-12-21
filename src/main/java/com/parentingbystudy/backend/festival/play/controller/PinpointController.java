package com.parentingbystudy.backend.festival.play.controller;

import com.parentingbystudy.backend.festival.play.dto.response.PinpointProblemResponse;
import com.parentingbystudy.backend.festival.play.service.PinpointQueryService;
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
@RequestMapping("/v1/games/{gameId}/years/{year}/festival/matches/{matchId}/pinpoint")
public class PinpointController {

    private final PinpointQueryService pinpointQueryService;

    @GetMapping
    public PinpointProblemResponse getPinpointProblem(
            @PathVariable Long gameId,
            @PathVariable int year,
            @PathVariable Long matchId,
            @AuthenticationPrincipal MemberPrincipal principal
    ) {
        if (principal == null) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED);
        }
        return pinpointQueryService.getPinpointProblem(principal.memberId(), gameId, year, matchId);
    }
}
