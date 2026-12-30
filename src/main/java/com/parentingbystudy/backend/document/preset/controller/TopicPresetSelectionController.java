package com.parentingbystudy.backend.document.preset.controller;

import com.parentingbystudy.backend.document.preset.service.TopicPresetSelectionService;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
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
public class TopicPresetSelectionController {

    private final TopicPresetSelectionService selectionService;

    @PostMapping("/v1/presets/{presetId}/selections")
    public ResponseEntity<JsonNode> selectPreset(
            @AuthenticationPrincipal MemberPrincipal member,
            @PathVariable String presetId,
            @RequestHeader(IdempotencyKey.HEADER) String key) {
        IdempotencyResult<JsonNode> result = selectionService.selectPreset(member.memberId(), presetId, key);
        return ResponseEntity.status(result.statusCode()).body(result.body());
    }
}
