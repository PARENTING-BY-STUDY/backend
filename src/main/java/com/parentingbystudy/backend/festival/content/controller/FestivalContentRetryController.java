package com.parentingbystudy.backend.festival.content.controller;

import com.parentingbystudy.backend.festival.content.dto.response.FestivalContentRetryResponse;
import com.parentingbystudy.backend.festival.content.service.FestivalContentRetryService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/games/{gameId}/years/{year}/festival")
public class FestivalContentRetryController {

    private final FestivalContentRetryService festivalContentRetryService;
    private final IdempotencyService idempotencyService;

    @PostMapping("/content-retries")
    public ResponseEntity<JsonNode> retryFestivalContent(
            @PathVariable Long gameId,
            @PathVariable int year,
            @RequestHeader(value = IdempotencyKey.HEADER, required = false) String idempotencyKey,
            HttpServletRequest httpRequest,
            Authentication authentication
    ) {
        Long memberId = extractMemberId(authentication);
        String operation = "POST " + httpRequest.getRequestURI();
        Map<String, Object> target = Map.of("gameId", gameId, "year", year);

        IdempotencyResult<JsonNode> result = idempotencyService.execute(
                memberId,
                idempotencyKey,
                true,
                operation,
                target,
                Map.of(),
                () -> {
                },
                () -> {
                    FestivalContentRetryResponse response = festivalContentRetryService.retryContent(
                            memberId,
                            gameId,
                            year
                    );
                    return new IdempotencyResult<>(HttpStatus.OK.value(), response);
                }
        );

        return ResponseEntity.status(result.statusCode()).body(result.body());
    }

    private Long extractMemberId(Authentication authentication) {
        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED);
        }

        Object principal = authentication.getPrincipal();
        if (principal instanceof MemberPrincipal memberPrincipal) {
            return memberPrincipal.memberId();
        }
        if (principal instanceof Long memberId) {
            return memberId;
        }

        try {
            return Long.parseLong(authentication.getName());
        } catch (NumberFormatException ex) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED);
        }
    }
}
