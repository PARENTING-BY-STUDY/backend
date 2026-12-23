package com.parentingbystudy.backend.debug.dto.request;

import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.ErrorResponse.FieldError;
import tools.jackson.databind.JsonNode;

import java.util.List;

public record DebugFestivalRunRequest(FestivalEventKind eventKind) {

    public static DebugFestivalRunRequest fromJson(JsonNode body) {
        if (body == null || !body.isObject()) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new FieldError("body", "객체 형식으로 입력해 주세요."))
            );
        }

        JsonNode eventKindNode = body.get("eventKind");
        if (eventKindNode == null || !eventKindNode.isString() || eventKindNode.stringValue().isBlank()) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new FieldError("eventKind", "실행할 수확제 종목을 입력해 주세요."))
            );
        }

        String rawEventKind = eventKindNode.stringValue().trim();
        try {
            return new DebugFestivalRunRequest(FestivalEventKind.valueOf(rawEventKind));
        } catch (IllegalArgumentException exception) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new FieldError("eventKind", "허용되지 않은 종목입니다."))
            );
        }
    }
}
