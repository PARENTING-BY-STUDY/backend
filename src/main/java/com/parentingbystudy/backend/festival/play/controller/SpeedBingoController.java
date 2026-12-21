package com.parentingbystudy.backend.festival.play.controller;

import com.parentingbystudy.backend.festival.play.dto.response.SpeedBingoContentResponse;
import com.parentingbystudy.backend.festival.play.service.SpeedBingoQueryService;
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
@RequestMapping("/v1/games/{gameId}/years/{year}/festival/matches/{matchId}/speed-bingo")
public class SpeedBingoController {

    private final SpeedBingoQueryService speedBingoQueryService;

    @GetMapping
    public SpeedBingoContentResponse getSpeedBingoContent(
            @PathVariable Long gameId,
            @PathVariable int year,
            @PathVariable Long matchId,
            @AuthenticationPrincipal MemberPrincipal principal
    ) {
        if (principal == null) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED);
        }
        return speedBingoQueryService.getSpeedBingoContent(principal.memberId(), gameId, year, matchId);
    }
}
