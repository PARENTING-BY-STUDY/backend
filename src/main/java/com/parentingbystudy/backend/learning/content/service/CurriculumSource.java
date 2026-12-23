package com.parentingbystudy.backend.learning.content.service;

import java.util.List;

// 커리큘럼 구성에 필요한 자료 분석 결과 (DOC-API-013)
public record CurriculumSource(
        List<Concept> concepts,
        List<Prerequisite> prerequisites,
        // 자료에 나온 순서대로 정렬된 원 단원
        List<Unit> units,
        // 단원 분할·통합 제안 (비어 있으면 원 단원 그대로 사용)
        List<Candidate> candidates
) {
    public CurriculumSource {
        concepts = List.copyOf(concepts);
        prerequisites = List.copyOf(prerequisites);
        units = List.copyOf(units);
        candidates = List.copyOf(candidates);
    }

    // 핵심 개념
    public record Concept(String key, String name) {
    }

    // 선행 관계: beforeKey를 먼저 학습
    public record Prerequisite(String beforeKey, String afterKey) {
    }

    // 원 단원: titleMissing이면 title은 임시 제목
    public record Unit(String key, String title, boolean titleMissing, List<String> conceptKeys) {

        public Unit {
            conceptKeys = List.copyOf(conceptKeys);
        }
    }

    // 단원 분할·통합 제안(제안 1개 = 소주제 1개)
    public record Candidate(Reason reason, List<String> unitKeys, List<String> conceptKeys) {

        public Candidate {
            unitKeys = List.copyOf(unitKeys);
            conceptKeys = List.copyOf(conceptKeys);
        }
    }

    // 제안 사유 (AI 서버 코드와 이름 동일)
    public enum Reason {
        // 개념 4개 초과: 분할
        CONCEPT_OVERFLOW,
        // 개념 2개 미만: 통합
        CONCEPT_SHORTAGE,
        // 선행 관계로 연결(개념 수는 충분): 통합
        PREREQUISITE_LINK
    }
}
