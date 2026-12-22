package com.parentingbystudy.backend.member.controller;

import com.parentingbystudy.backend.global.security.MemberPrincipal;
import com.parentingbystudy.backend.member.dto.response.MemberEntryResponse;
import com.parentingbystudy.backend.member.service.MemberEntryService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/members/me")
@RequiredArgsConstructor
public class MemberEntryController {

    private final MemberEntryService memberEntryService;

    @GetMapping("/entry")
    public MemberEntryResponse getEntry(@AuthenticationPrincipal MemberPrincipal member) {
        return memberEntryService.getEntry(member.memberId());
    }
}
