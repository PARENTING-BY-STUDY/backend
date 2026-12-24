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
        // 상하위·혼동 관계: 정리 노트의 이전 단원 연결에만 쓰고 커리큘럼에는 쓰지 않는다. (DOC-011)
        List<Hierarchy> hierarchies,
        List<Confusion> confusions,
        // 원문 순서
        List<SourceUnit> sourceUnits,
        // 제안이 없으면 빈 목록
        List<UnitCandidate> unitCandidates
) {

    // 예전 버전의 AI 서버는 상하위·혼동 관계를 보내지 않아 두 값이 null로 들어온다.
    // 어느 서버를 먼저 배포해도 오류가 나지 않도록, 값이 없으면 "관계 없음"인 빈 목록으로 바꿔 둔다. (DOC-011)
    public ConceptGraphResponse {
        hierarchies = hierarchies == null ? List.of() : hierarchies;
        confusions = confusions == null ? List.of() : confusions;
    }

    // 핵심 개념: key는 자료 안에서 유일
    public record Concept(String key, String name) {
    }

    // 선행 관계: beforeKey를 먼저 학습
    public record Prerequisite(String beforeKey, String afterKey) {
    }

    // 상하위 관계: broaderKey가 narrowerKey를 포함하는 더 넓은 개념
    public record Hierarchy(String broaderKey, String narrowerKey) {
    }

    // 혼동 관계: 두 개념을 헷갈리기 쉽다. 방향이 없어 first와 second의 순서에는 뜻이 없다.
    public record Confusion(String firstKey, String secondKey) {
    }

    // 원 단원: titleMissing이 true일 시 title은 임시 제목
    public record SourceUnit(String key, String title, boolean titleMissing, List<String> conceptKeys) {
    }

    // 단원 분할·통합 제안: reasonCode는 제안 사유
    public record UnitCandidate(String reasonCode, List<String> unitKeys, List<String> conceptKeys) {
    }
}
