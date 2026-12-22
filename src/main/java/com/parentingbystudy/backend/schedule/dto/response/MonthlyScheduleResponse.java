package com.parentingbystudy.backend.schedule.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

public record MonthlyScheduleResponse(
        int year,
        int month,
        List<SlotResponse> slots
) {
    public record SlotResponse(
            String slotId,
            int position,
            String activityType,

            @JsonInclude(JsonInclude.Include.NON_NULL)
            String documentId
    ){
    }
}
