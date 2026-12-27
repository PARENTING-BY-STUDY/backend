package com.parentingbystudy.backend.festival.play.controller;

import com.parentingbystudy.backend.festival.core.service.FestivalConstants;
import com.parentingbystudy.backend.festival.play.dto.request.WordPuzzleSubmitRequest;
import com.parentingbystudy.backend.festival.play.dto.response.WordPuzzleResponse;
import com.parentingbystudy.backend.festival.play.service.WordPuzzleQueryService;
import com.parentingbystudy.backend.festival.play.service.WordPuzzleSubmissionService;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

// 워드 퍼즐 문제 조회, 답안 제출 (FES-API-016, FES-API-005)
@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/games/{gameId}/years/{year}/festival/matches/{matchId}/word-puzzle")
public class WordPuzzleController {

    // 연차, 경기 번호 오류 문구
    private static final String YEAR_RANGE = "연차는 1~6 사이여야 합니다.";
    private static final String MATCH_ID_RANGE = "경기 번호는 1 이상이어야 합니다.";

    // 문제 조회, 답안 제출
    private final WordPuzzleQueryService queryService;
    private final WordPuzzleSubmissionService submissionService;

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

    // 답안 제출
    @PostMapping("/submissions")
    public ResponseEntity<JsonNode> submit(@AuthenticationPrincipal MemberPrincipal member,
                                           @RequestHeader(IdempotencyKey.HEADER) String key,
                                           @PathVariable long gameId,
                                           @Min(value = FestivalConstants.MIN_GAME_YEAR, message = YEAR_RANGE)
                                           @Max(value = FestivalConstants.MAX_GAME_YEAR, message = YEAR_RANGE)
                                           @PathVariable int year,
                                           @Positive(message = MATCH_ID_RANGE)
                                           @PathVariable long matchId,
                                           @Valid @RequestBody WordPuzzleSubmitRequest request) {
        IdempotencyResult<JsonNode> result =
                submissionService.submit(member.memberId(), key, gameId, year, matchId, request);
        return ResponseEntity.status(result.statusCode()).body(result.body());
    }
}