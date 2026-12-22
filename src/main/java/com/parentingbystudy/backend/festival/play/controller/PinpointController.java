package com.parentingbystudy.backend.festival.play.controller;

import com.parentingbystudy.backend.festival.play.dto.request.PinpointSubmitRequest;
import com.parentingbystudy.backend.festival.play.dto.response.PinpointProblemResponse;
import com.parentingbystudy.backend.festival.play.dto.response.PinpointSubmitResponse;
import com.parentingbystudy.backend.festival.play.service.PinpointQueryService;
import com.parentingbystudy.backend.festival.play.service.PinpointSubmissionService;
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
@RequestMapping("/v1/games/{gameId}/years/{year}/festival/matches/{matchId}/pinpoint")
public class PinpointController {

    private final PinpointQueryService pinpointQueryService;
    private final PinpointSubmissionService pinpointSubmissionService;
    private final IdempotencyService idempotencyService;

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

    @PostMapping("/submissions")
    public ResponseEntity<JsonNode> submitPinpointAnswer(
            @PathVariable Long gameId,
            @PathVariable int year,
            @PathVariable Long matchId,
            @RequestHeader(value = IdempotencyKey.HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody PinpointSubmitRequest request,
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
        normalizedInput.put("problemId", request.problemId().trim());
        normalizedInput.put("sentenceId", request.sentenceId().trim());
        normalizedInput.put("evidenceId", request.evidenceId().trim());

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
                    PinpointSubmitResponse response = pinpointSubmissionService.submitAnswer(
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
