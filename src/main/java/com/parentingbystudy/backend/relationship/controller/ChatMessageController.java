package com.parentingbystudy.backend.relationship.controller;

import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import com.parentingbystudy.backend.relationship.dto.request.ChatMessageRequest;
import com.parentingbystudy.backend.relationship.dto.response.ChatMessageResponse;
import com.parentingbystudy.backend.relationship.service.ChatMessageService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/v1/games/{gameId}/chat/messages")
@RequiredArgsConstructor
public class ChatMessageController {
    private final ChatMessageService service;

    @PostMapping
    public ChatMessageResponse send(@AuthenticationPrincipal MemberPrincipal member,
                                    @PathVariable long gameId,
                                    @RequestHeader(IdempotencyKey.HEADER) String key,
                                    @RequestBody JsonNode body) {
        return service.send(member.memberId(), gameId, key, ChatMessageRequest.fromJson(body));
    }
}
