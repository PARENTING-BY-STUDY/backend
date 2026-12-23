package com.parentingbystudy.backend.integration.ai.dto;

import java.util.List;

// 자료 1개의 개념 분석 결과 (AI-API-009)
public record ConceptGraphResponse(
        // 공통 자료 ID (tbl_source.source_id)
        String documentId,
        // 이 결과를 만든 개념 추출 시도
        String sourceAttemptId,
        List<Concept> concepts,
        List<Prerequisite> prerequisites,
        // 원문 순서
        List<SourceUnit> sourceUnits,
        // 제안이 없으면 빈 목록
        List<UnitCandidate> unitCandidates
) {

    // 핵심 개념: key는 자료 안에서 유일
    public record Concept(String key, String name) {
    }

    // 선행 관계: beforeKey를 먼저 학습
    public record Prerequisite(String beforeKey, String afterKey) {
    }

    // 원 단원: titleMissing이 true일 시 title은 임시 제목
    public record SourceUnit(String key, String title, boolean titleMissing, List<String> conceptKeys) {
    }

    // 단원 분할·통합 제안: reasonCode는 제안 사유
    public record UnitCandidate(String reasonCode, List<String> unitKeys, List<String> conceptKeys) {
    }
}
