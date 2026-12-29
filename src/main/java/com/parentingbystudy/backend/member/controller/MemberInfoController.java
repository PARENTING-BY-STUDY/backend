package com.parentingbystudy.backend.member.controller;

import com.parentingbystudy.backend.global.security.MemberPrincipal;
import com.parentingbystudy.backend.member.dto.response.MemberInfoResponse;
import com.parentingbystudy.backend.member.service.MemberInfoService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class MemberInfoController {

    private final MemberInfoService service;

    @GetMapping("/v1/members/me")
    public MemberInfoResponse getMemberInfo(@AuthenticationPrincipal MemberPrincipal member) {
        return service.getMemberInfo(member.memberId());
    }
}
