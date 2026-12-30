package com.parentingbystudy.backend.room.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.parentingbystudy.backend.room.entity.RoomSlot;

import java.util.List;

public record RoomResponse(List<Slot> slots) {

    public record Slot(RoomSlot slot, @JsonInclude(JsonInclude.Include.ALWAYS) String furnitureId) {
    }
}
