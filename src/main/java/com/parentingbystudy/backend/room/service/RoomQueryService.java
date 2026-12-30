package com.parentingbystudy.backend.room.service;

import com.parentingbystudy.backend.global.security.ResourceAccessService;
import com.parentingbystudy.backend.room.dto.response.RoomResponse;
import com.parentingbystudy.backend.room.entity.RoomSlot;
import com.parentingbystudy.backend.room.repository.RoomPlacementRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class RoomQueryService {

    private final ResourceAccessService resourceAccessService;
    private final RoomPlacementRepository roomPlacementRepository;

    @Transactional(readOnly = true)
    public RoomResponse getRoom(long memberId, long gameId) {
        resourceAccessService.requireGame(memberId, gameId);

        // 방 배치는 육성 회차가 바뀌어도 같은 회원이 공유한다. (SHP-API-006)
        var placements = roomPlacementRepository.findByMemberId(memberId);
        List<RoomResponse.Slot> slots = Arrays.stream(RoomSlot.values())
                .map(slot -> new RoomResponse.Slot(slot, Objects.toString(placements.get(slot), null)))
                .toList();
        return new RoomResponse(slots);
    }
}
