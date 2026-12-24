package com.parentingbystudy.backend.activity.quiz.controller;

import com.parentingbystudy.backend.activity.quiz.dto.response.ActivitySlotDetailResponse;
import com.parentingbystudy.backend.activity.quiz.service.ActivitySlotResumeService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class ActivitySlotDetailController {

    private final ActivitySlotResumeService activitySlotResumeService;

    // 저장된 행동칸 상태와 이어서 풀 문항을 반환한다. (ACT-API-011)
    @GetMapping("/v1/games/{gameId}/activity-slots/{slotId}")
    public ResponseEntity<ActivitySlotDetailResponse> getActivitySlot(
            @AuthenticationPrincipal MemberPrincipal member,
            @PathVariable("gameId") long gameId,
            @PathVariable("slotId") long slotId) {
        if (member == null) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED);
        }

        ActivitySlotDetailResponse detail =
                activitySlotResumeService.getDetail(member.memberId(), gameId, slotId);

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(detail);
    }
}