package com.parentingbystudy.backend.schedule.dto.request;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import tools.jackson.databind.JsonNode;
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
    ) {
        @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
        public static SlotRequest fromJson(
                @JsonProperty("position") JsonNode position,
                @JsonProperty("activityType") JsonNode activityType,
                @JsonProperty("documentId") JsonNode documentId) {

            // JSON 자동 타입 변환을 방지하고 API 명세의 입력 타입을 검증한다. (SCH-API-001)
            return new SlotRequest(
                    readPosition(position),
                    readString(activityType, "activityType"),
                    readString(documentId, "documentId")
            );
        }

        private static Integer readPosition(JsonNode node) {
            if (node == null || node.isNull() || node.isMissingNode()) {
                return null;
            }

            if (!node.isIntegralNumber() || !node.canConvertToInt()) {
                throw new IllegalArgumentException("position은 정수여야 합니다.");
            }

            return node.intValue();
        }

        private static String readString(JsonNode node, String field) {
            if (node == null || node.isNull() || node.isMissingNode()) {
                return null;
            }

            if (!node.isString()) {
                throw new IllegalArgumentException(field + "는 문자열이어야 합니다.");
            }

            return node.stringValue();
        }
    }
}
