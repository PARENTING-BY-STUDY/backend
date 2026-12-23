package com.parentingbystudy.backend.learning.content.service;

import java.util.List;

// 확정된 커리큘럼 (DOC-API-013)
public record CurriculumPlan(
        // 학습 순서대로 정렬된 소주제
        List<Subtopic> subtopics
) {

    public CurriculumPlan {
        subtopics = List.copyOf(subtopics);
    }

    // 소주제: title은 화면에 표시되는 제목
    public record Subtopic(String title, List<String> conceptKeys) {

        public Subtopic {
            conceptKeys = List.copyOf(conceptKeys);
        }
    }
}
