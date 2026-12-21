package com.parentingbystudy.backend.learning.progress.controller;

import com.parentingbystudy.backend.learning.progress.dto.request.SubtopicEntryRequest;
import com.parentingbystudy.backend.learning.progress.dto.response.SubtopicEntryResponse;
import com.parentingbystudy.backend.learning.progress.service.SubtopicEntryService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class SubtopicEntryController {

    private final SubtopicEntryService service;

    @PostMapping("/v1/games/{gameId}/subtopics/{subtopicId}/entries")
    public SubtopicEntryResponse enter(
            @PathVariable long gameId,
            @PathVariable long subtopicId,
            @RequestHeader(value = IdempotencyKey.HEADER, required = false) String key,
            @RequestBody(required = false) SubtopicEntryRequest request,
            @AuthenticationPrincipal MemberPrincipal member
    ) {
        // AUTH-API-007 필터가 검증한 회원만 사용한다. 익명 사용자나 내부 서비스 계정은 회원으로 처리하지 않는다.
        if (member == null) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED);
        }
        return service.enter(member.memberId(), gameId, subtopicId, request != null && request.resume(), key);
    }
}
