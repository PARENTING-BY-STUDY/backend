package com.parentingbystudy.backend.integration.ai.dto;

import java.util.List;

public record ChatResponseRequest(String question, String topicCard, List<String> documentIds,
                                  String emotion, int gameYear, int gameMonth,
                                  List<RecentRecord> recentRecords) {
    public record RecentRecord(String type, int gameYear, int gameMonth, String summary) {
    }
}
