package com.parentingbystudy.backend.daughter.core.controller;

import com.parentingbystudy.backend.daughter.core.dto.response.DaughterMainResponse;
import com.parentingbystudy.backend.daughter.core.service.DaughterMainService;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/games")
@RequiredArgsConstructor
public class DaughterMainController {

    private final DaughterMainService daughterMainService;

    @GetMapping("/{gameId}")
    public DaughterMainResponse getMain(@AuthenticationPrincipal MemberPrincipal member,
                                        @PathVariable long gameId) {
        return daughterMainService.getMain(member.memberId(), gameId);
    }
}
