package com.parentingbystudy.backend.festival.play.controller;

import com.parentingbystudy.backend.festival.core.service.FestivalConstants;
import com.parentingbystudy.backend.festival.play.dto.response.WordPuzzleResponse;
import com.parentingbystudy.backend.festival.play.service.WordPuzzleQueryService;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;

// 워드 퍼즐 문제 조회 (FES-API-016)
@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/games/{gameId}/years/{year}/festival/matches/{matchId}/word-puzzle")
public class WordPuzzleController {

    // 연차, 경기 번호 오류 문구
    private static final String YEAR_RANGE = "연차는 1~6 사이여야 합니다.";
    private static final String MATCH_ID_RANGE = "경기 번호는 1 이상이어야 합니다.";

    private final WordPuzzleQueryService queryService;

    // 현재 문제 조회
    @GetMapping
    public WordPuzzleResponse getPuzzle(@AuthenticationPrincipal MemberPrincipal member,
                                        @PathVariable long gameId,
                                        @Min(value = FestivalConstants.MIN_GAME_YEAR, message = YEAR_RANGE)
                                        @Max(value = FestivalConstants.MAX_GAME_YEAR, message = YEAR_RANGE)
                                        @PathVariable int year,
                                        @Positive(message = MATCH_ID_RANGE)
                                        @PathVariable long matchId) {
        return queryService.getPuzzle(member.memberId(), gameId, year, matchId);
    }
}