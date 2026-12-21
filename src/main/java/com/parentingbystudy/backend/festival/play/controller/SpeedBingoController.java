package com.parentingbystudy.backend.festival.play.controller;

import com.parentingbystudy.backend.festival.play.dto.request.SpeedBingoSubmitRequest;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBingoContentResponse;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBingoSubmitResponse;
import com.parentingbystudy.backend.festival.play.service.SpeedBingoQueryService;
import com.parentingbystudy.backend.festival.play.service.SpeedBingoSubmissionService;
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
@RequestMapping("/v1/games/{gameId}/years/{year}/festival/matches/{matchId}/speed-bingo")
public class SpeedBingoController {

    private final SpeedBingoQueryService speedBingoQueryService;
    private final SpeedBingoSubmissionService speedBingoSubmissionService;
    private final IdempotencyService idempotencyService;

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

    @PostMapping("/submissions")
    public ResponseEntity<JsonNode> submitSpeedBingoAnswer(
            @PathVariable Long gameId,
            @PathVariable int year,
            @PathVariable Long matchId,
            @RequestHeader(value = IdempotencyKey.HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody SpeedBingoSubmitRequest request,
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
        normalizedInput.put("cellId", request.cellId() == null ? null : request.cellId().trim());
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
                    SpeedBingoSubmitResponse response = speedBingoSubmissionService.submitAnswer(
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
