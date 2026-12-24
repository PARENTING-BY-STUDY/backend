package com.parentingbystudy.backend.learning.content.service;

import com.parentingbystudy.backend.integration.ai.dto.ConceptGraphResponse;
import com.parentingbystudy.backend.integration.ai.dto.ConceptGraphResponse.Concept;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

// 개념과 개념 사이의 관계 1개. AI 서버가 Neo4j에 저장한 관계를 옮겨 담는다. (AI-API-002, DOC-011)
// key는 비교할 때 쓰는 값이고, name은 화면에 보여 줄 이름이다.
record ConceptRelation(Type type, String sourceKey, String sourceName, String targetKey, String targetName) {

    // 관계 종류. AI 서버(AI-API-002)가 쓰는 이름과 같게 맞춘다.
    enum Type {
        // 선행: source를 먼저 알아야 target을 이해할 수 있다.
        PREREQUISITE,
        // 상하위: source가 target을 포함하는 더 넓은 개념이다.
        HIERARCHY,
        // 혼동: 두 개념을 헷갈리기 쉽다. 방향이 없다.
        CONFUSION
    }

    // AI 서버 응답(AI-API-009)을 노트에서 쓰는 관계 목록으로 바꾼다.
    // 응답 모양을 아는 곳을 이 메서드 하나로 모아 두어, 응답이 바뀌어도 PriorUnitLinks와 서비스는 고치지 않게 한다.
    static List<ConceptRelation> from(ConceptGraphResponse graph) {
        // 관계에는 키만 들어 있으므로, 키로 화면용 이름을 찾는 표를 먼저 만든다. 예: "atp" → "ATP"
        Map<String, String> names = graph.concepts().stream()
                .collect(Collectors.toMap(Concept::key, Concept::name));

        List<ConceptRelation> relations = new ArrayList<>();
        for (var prerequisite : graph.prerequisites()) {
            add(relations, names, Type.PREREQUISITE, prerequisite.beforeKey(), prerequisite.afterKey());
        }
        // 넓은 개념을 출발점으로 넣어야 화면에 "넓은 개념 → 좁은 개념의 상위 개념"으로 바르게 나온다.
        for (var hierarchy : graph.hierarchies()) {
            add(relations, names, Type.HIERARCHY, hierarchy.broaderKey(), hierarchy.narrowerKey());
        }
        // 혼동은 방향이 없으므로 받은 순서대로 넣는다. 어느 쪽이 이전 장이든 connects가 양쪽을 모두 비교한다.
        // 방향이 없어 (확산, 삼투)와 (삼투, 확산)은 같은 관계다. 둘 다 오면 먼저 온 것만 남긴다.
        // 이름은 서로 다른 개념끼리 같을 수도 있으므로 키로 비교한다. 선행·상하위는 방향이 뜻이므로 합치지 않는다.
        for (var confusion : graph.confusions()) {
            boolean alreadyAdded = relations.stream().anyMatch(relation -> relation.type() == Type.CONFUSION
                    && relation.connects(confusion.firstKey(), confusion.secondKey()));
            if (!alreadyAdded) {
                add(relations, names, Type.CONFUSION, confusion.firstKey(), confusion.secondKey());
            }
        }
        return relations;
    }

    // 두 키의 이름을 찾아 관계를 추가한다.
    // 이름을 모르는 개념이 있으면 화면에 "null"이 보이지 않도록 그 관계만 건너뛴다.
    private static void add(List<ConceptRelation> relations, Map<String, String> names,
                            Type type, String sourceKey, String targetKey) {
        if (names.containsKey(sourceKey) && names.containsKey(targetKey)) {
            relations.add(new ConceptRelation(type, sourceKey, names.get(sourceKey),
                    targetKey, names.get(targetKey)));
        }
    }

    // 관계의 양쪽 끝이 a와 b인지 확인한다.
    // 어느 쪽이 현재 단원의 개념인지는 관계마다 다르므로 두 방향을 모두 비교한다.
    boolean connects(String a, String b) {
        return (sourceKey.equals(a) && targetKey.equals(b))
                || (sourceKey.equals(b) && targetKey.equals(a));
    }

    // 노트에 보여 줄 연결 내용. 명세 예시("광합성 → 세포 호흡의 선행 개념")와 같은 모양으로 만든다. (DOC-API-015)
    // 화살표는 항상 source에서 target으로 그려, 어떤 개념이 먼저이거나 더 넓은지 뒤바뀌지 않게 한다.
    String description() {
        return switch (type) {
            case PREREQUISITE -> sourceName + " → " + targetName + "의 선행 개념";
            case HIERARCHY -> sourceName + " → " + targetName + "의 상위 개념";
            case CONFUSION -> sourceName + " ↔ " + targetName + ", 헷갈리기 쉬운 개념";
        };
    }
}
