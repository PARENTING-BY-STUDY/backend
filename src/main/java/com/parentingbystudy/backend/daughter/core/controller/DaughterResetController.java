package com.parentingbystudy.backend.daughter.core.controller;

import com.parentingbystudy.backend.daughter.core.dto.request.DaughterResetRequest;
import com.parentingbystudy.backend.daughter.core.service.DaughterResetService;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@RestController
@RequiredArgsConstructor
public class DaughterResetController {

    private final DaughterResetService service;

    @PostMapping("/v1/games/{gameId}/resets")
    public ResponseEntity<JsonNode> reset(@AuthenticationPrincipal MemberPrincipal member,
                                          @PathVariable long gameId,
                                          @RequestHeader(IdempotencyKey.HEADER) String key,
                                          @RequestBody JsonNode body) {
        var result = service.reset(member.memberId(), gameId, key, DaughterResetRequest.fromJson(body));
        return ResponseEntity.status(result.statusCode()).body(result.body());
    }
}
