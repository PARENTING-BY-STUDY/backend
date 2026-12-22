package com.parentingbystudy.backend.festival.play.controller;

import com.parentingbystudy.backend.festival.play.dto.request.SpeedBellStrikeRequest;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBellContentResponse;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBellStrikeResponse;
import com.parentingbystudy.backend.festival.play.service.SpeedBellQueryService;
import com.parentingbystudy.backend.festival.play.service.SpeedBellSubmissionService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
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

@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/games/{gameId}/years/{year}/festival/matches/{matchId}/speed-bell")
public class SpeedBellController {

    private final SpeedBellQueryService speedBellQueryService;
    private final SpeedBellSubmissionService speedBellSubmissionService;
    private final IdempotencyService idempotencyService;

    @GetMapping
    public SpeedBellContentResponse getSpeedBellContent(
            @PathVariable Long gameId,
            @PathVariable int year,
            @PathVariable Long matchId,
            @AuthenticationPrincipal MemberPrincipal principal
    ) {
        if (principal == null) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED);
        }
        return speedBellQueryService.getSpeedBellContent(principal.memberId(), gameId, year, matchId);
    }

    @PostMapping("/strikes")
    public ResponseEntity<JsonNode> submitSpeedBellStrike(
            @PathVariable Long gameId,
            @PathVariable int year,
            @PathVariable Long matchId,
            @RequestHeader(value = IdempotencyKey.HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody SpeedBellStrikeRequest request,
            HttpServletRequest httpRequest,
            @AuthenticationPrincipal MemberPrincipal principal
    ) {
        if (principal == null) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED);
        }

        Long memberId = principal.memberId();
        String operation = "POST " + httpRequest.getRequestURI();
        Map<String, Object> target = Map.of("gameId", gameId, "year", year, "matchId", matchId);
        Map<String, Object> normalizedInput = new LinkedHashMap<>();
        normalizedInput.put("roundId", request.roundId().trim());
        normalizedInput.put("cardId", request.cardId().trim());
        normalizedInput.put("action", request.action().trim());
        normalizedInput.put("elapsedMs", request.elapsedMs());

        IdempotencyResult<JsonNode> result = idempotencyService.execute(
                memberId,
                idempotencyKey,
                true,
                operation,
                target,
                normalizedInput,
                () -> {
                },
                () -> {
                    SpeedBellStrikeResponse response = speedBellSubmissionService.submitStrike(
                            memberId,
                            gameId,
                            year,
                            matchId,
                            request
                    );
                    return new IdempotencyResult<>(HttpStatus.OK.value(), response);
                }
        );

        return ResponseEntity.status(result.statusCode()).body(result.body());
    }
}
