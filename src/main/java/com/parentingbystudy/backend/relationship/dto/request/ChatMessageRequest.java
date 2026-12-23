package com.parentingbystudy.backend.relationship.dto.request;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.ErrorResponse.FieldError;
import tools.jackson.databind.JsonNode;
import java.util.List;

public record ChatMessageRequest(TopicCard topicCard, String message, Long slotId) {

    public enum TopicCard {
        VILLAGE_NEWS("VILLAGE_NEWS"), FRIEND_STORY("FRIEND_STORY"),
        STUDY("STUDY_QUESTION"), WORRY("WORRIES");

        private final String databaseCode;

        TopicCard(String databaseCode) {
            this.databaseCode = databaseCode;
        }

        public String databaseCode() {
            return databaseCode;
        }
    }

    public static ChatMessageRequest fromJson(JsonNode body) {
        if (body == null || !body.isObject()) {
            throw invalid(ErrorCode.INVALID_INPUT, "body");
        }
        String topic = string(body.get("topicCard"), "topicCard");
        String message = string(body.get("message"), "message");
        TopicCard card;
        try {
            card = TopicCard.valueOf(topic);
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw invalid(ErrorCode.CHAT_MESSAGE_INVALID, "topicCard");
        }
        if (message == null || message.isBlank()) {
            throw invalid(ErrorCode.CHAT_MESSAGE_INVALID, "message");
        }
        String slot = string(body.get("slotId"), "slotId");
        Long slotId = null;
        if (slot != null) {
            try {
                slotId = Long.valueOf(slot);
                if (slotId <= 0) {
                    throw new NumberFormatException();
                }
            } catch (NumberFormatException exception) {
                throw invalid(ErrorCode.INVALID_INPUT, "slotId");
            }
        }
        return new ChatMessageRequest(card, message, slotId);
    }

    private static String string(JsonNode node, String field) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isString()) {
            throw invalid(ErrorCode.INVALID_INPUT, field);
        }
        return node.stringValue();
    }

    private static BusinessException invalid(ErrorCode code, String field) {
        return new BusinessException(code, List.of(new FieldError(field, "입력값을 확인해 주세요.")));
    }
}
