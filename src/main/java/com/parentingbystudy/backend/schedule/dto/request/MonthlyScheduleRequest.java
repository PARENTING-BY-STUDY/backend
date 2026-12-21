package com.parentingbystudy.backend.schedule.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.util.List;

public record MonthlyScheduleRequest(

        @NotNull(message = "행동칸을 입력해 주세요.")
        @Size(min = 3, max = 3, message = "행동칸은 정확히 3개여야 합니다.")
        List<@NotNull @Valid SlotRequest> slots
) {
    public record SlotRequest(

            @NotNull(message = "행동칸 순번을 입력해 주세요.")
            @Min(value = 1, message = "순번은 1 이상이어야 합니다.")
            @Max(value = 3, message = "순번은 3 이하여야 합니다.")
            Integer position,

            @NotBlank(message = "활동 유형을 입력해 주세요.")
            String activityType,

            String documentId
    ){
    }
}
