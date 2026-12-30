package com.parentingbystudy.backend.room.controller;

import com.parentingbystudy.backend.global.security.MemberPrincipal;
import com.parentingbystudy.backend.room.dto.response.RoomResponse;
import com.parentingbystudy.backend.room.service.RoomQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class RoomController {

    private final RoomQueryService roomQueryService;

    @GetMapping("/v1/games/{gameId}/room")
    public RoomResponse getRoom(@AuthenticationPrincipal MemberPrincipal member,
                                @PathVariable long gameId) {
        return roomQueryService.getRoom(member.memberId(), gameId);
    }
}
