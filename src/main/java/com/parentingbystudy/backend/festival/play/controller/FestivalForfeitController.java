package com.parentingbystudy.backend.festival.play.controller;

import com.parentingbystudy.backend.festival.play.service.FestivalForfeitService;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@RestController
@RequiredArgsConstructor
public class FestivalForfeitController {

    private final FestivalForfeitService forfeitService;

    @PostMapping("/v1/games/{gameId}/years/{year}/festival/matches/{matchId}/forfeits")
    public ResponseEntity<JsonNode> forfeit(
            @AuthenticationPrincipal MemberPrincipal member,
            @PathVariable long gameId,
            @PathVariable @Min(1) @Max(6) int year,
            @PathVariable long matchId,
            @RequestHeader(IdempotencyKey.HEADER) String key) {
        var result = forfeitService.forfeit(member.memberId(), key, gameId, year, matchId);
        return ResponseEntity.status(result.statusCode()).body(result.body());
    }
}
