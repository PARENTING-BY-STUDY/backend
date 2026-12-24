package com.parentingbystudy.backend.learning.content.service;

import com.parentingbystudy.backend.integration.ai.dto.ConceptGraphResponse;
import com.parentingbystudy.backend.integration.ai.dto.ConceptGraphResponse.Concept;
import com.parentingbystudy.backend.integration.ai.dto.ConceptGraphResponse.Confusion;
import com.parentingbystudy.backend.integration.ai.dto.ConceptGraphResponse.Hierarchy;
import com.parentingbystudy.backend.integration.ai.dto.ConceptGraphResponse.Prerequisite;
import com.parentingbystudy.backend.learning.content.dto.response.LearningNoteResponse.Link;
import com.parentingbystudy.backend.learning.content.repository.LearningNoteRepository.ConceptRow;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

// AI 응답의 관계를 이전 단원 연결로 바꾸는 계산만 확인한다. (DOC-011)
class PriorUnitLinksTest {

    // 공통 자료 301의 장 10(빛, 확산), 장 20(물질대사), 장 30(광합성, 삼투). 지금 배우는 장은 30이다.
    private static final List<ConceptRow> CONCEPTS = List.of(
            new ConceptRow(301L, 10L, "빛"), new ConceptRow(301L, 10L, "확산"),
            new ConceptRow(301L, 20L, "물질대사"),
            new ConceptRow(301L, 30L, "광합성"), new ConceptRow(301L, 30L, "삼투"));

    @Test
    void convertsEachRelationTypeInChapterOrder() {
        // 관계 종류가 섞여 있어도 결과는 장 순서(10 → 20)로 나와야 한다.
        assertEquals(List.of(new Link("10", "PREREQUISITE", "빛 → 광합성의 선행 개념"),
                        new Link("10", "CONFUSION", "확산 ↔ 삼투, 헷갈리기 쉬운 개념"),
                        new Link("20", "HIERARCHY", "물질대사 → 광합성의 상위 개념")),
                create(List.of(new Prerequisite("빛", "광합성")),
                        List.of(new Hierarchy("물질대사", "광합성")),
                        List.of(new Confusion("확산", "삼투"))));
    }

    @Test
    void keepsRelationDirectionWhenCurrentConceptComesFirst() {
        // 현재 장의 개념이 앞에 와도 연결은 이전 장(20)을 가리키고, 설명의 방향은 뒤집히지 않는다.
        assertEquals(List.of(new Link("20", "PREREQUISITE", "광합성 → 물질대사의 선행 개념"),
                        new Link("20", "HIERARCHY", "광합성 → 물질대사의 상위 개념")),
                create(List.of(new Prerequisite("광합성", "물질대사")),
                        List.of(new Hierarchy("광합성", "물질대사")), List.of()));
    }

    @Test
    void linksConfusionToPreviousChapterInEitherOrder() {
        // 혼동은 방향이 없다. 이전 장의 개념(확산)이 앞에 오든 뒤에 오든 이전 장 10으로 연결되어야 한다.
        assertEquals(List.of(new Link("10", "CONFUSION", "확산 ↔ 삼투, 헷갈리기 쉬운 개념")),
                create(List.of(), List.of(), List.of(new Confusion("확산", "삼투"))));
        assertEquals(List.of(new Link("10", "CONFUSION", "삼투 ↔ 확산, 헷갈리기 쉬운 개념")),
                create(List.of(), List.of(), List.of(new Confusion("삼투", "확산"))));
    }

    @Test
    void showsSameConfusionOnlyOnceRegardlessOfOrder() {
        // 순서만 바뀐 관계와 똑같이 반복된 관계는 모두 같은 뜻이다. 먼저 온 "확산 ↔ 삼투"만 남아야 한다.
        assertEquals(List.of(new Link("10", "CONFUSION", "확산 ↔ 삼투, 헷갈리기 쉬운 개념")),
                create(List.of(), List.of(), List.of(new Confusion("확산", "삼투"), new Confusion("삼투", "확산"),
                        new Confusion("확산", "삼투"))));
    }

    @Test
    void keepsConfusionForEachPreviousChapter() {
        // "확산"이 이전 장 10과 20에 모두 있으면, 같은 혼동 관계라도 돌아가서 볼 장이 다르므로 장마다 하나씩 남긴다.
        List<ConceptRow> concepts = List.of(new ConceptRow(301L, 10L, "확산"), new ConceptRow(301L, 20L, "확산"),
                new ConceptRow(301L, 30L, "삼투"));

        assertEquals(List.of(new Link("10", "CONFUSION", "확산 ↔ 삼투, 헷갈리기 쉬운 개념"),
                        new Link("20", "CONFUSION", "확산 ↔ 삼투, 헷갈리기 쉬운 개념")),
                create(concepts, List.of(), List.of(),
                        List.of(new Confusion("확산", "삼투"), new Confusion("삼투", "확산"))));
    }

    @Test
    void keepsDifferentRelationTypesAndDirectionsOfSamePair() {
        // 같은 두 개념이라도 관계 종류가 다르면 각각 보여 준다.
        // 선행·상하위는 방향이 뜻이므로, 반대 방향이 함께 와도 하나로 합치거나 뒤집지 않는다.
        assertEquals(List.of(new Link("10", "PREREQUISITE", "빛 → 광합성의 선행 개념"),
                        new Link("10", "PREREQUISITE", "광합성 → 빛의 선행 개념"),
                        new Link("10", "HIERARCHY", "빛 → 광합성의 상위 개념"),
                        new Link("10", "HIERARCHY", "광합성 → 빛의 상위 개념"),
                        new Link("10", "CONFUSION", "빛 ↔ 광합성, 헷갈리기 쉬운 개념")),
                create(List.of(new Prerequisite("빛", "광합성"), new Prerequisite("광합성", "빛")),
                        List.of(new Hierarchy("빛", "광합성"), new Hierarchy("광합성", "빛")),
                        List.of(new Confusion("빛", "광합성"))));
    }

    @Test
    void ignoresRelationsThatDoNotJoinCurrentAndPreviousChapters() {
        // 세 종류 모두 ① 이전 장끼리 ② 현재 장 안 ③ 공개되지 않은 장(세포 호흡)과의 관계는 나오지 않아야 한다.
        assertTrue(create(
                List.of(new Prerequisite("빛", "물질대사"), new Prerequisite("광합성", "삼투"),
                        new Prerequisite("세포 호흡", "광합성")),
                List.of(new Hierarchy("물질대사", "빛"), new Hierarchy("광합성", "삼투"),
                        new Hierarchy("세포 호흡", "광합성")),
                List.of(new Confusion("빛", "확산"), new Confusion("광합성", "삼투"),
                        new Confusion("광합성", "세포 호흡"))).isEmpty());
    }

    @Test
    void removesDuplicatesAndReturnsEmptyWithoutRelations() {
        var relation = new Prerequisite("빛", "광합성");
        assertEquals(1, create(List.of(relation, relation), List.of(), List.of()).size());
        assertTrue(create(List.of(), List.of(), List.of()).isEmpty());
    }

    // AI 응답 모양 그대로 만들어 변환(ConceptRelation)과 계산(PriorUnitLinks)을 함께 확인한다.
    // 테스트에서는 비교용 키와 화면용 이름을 같은 값으로 쓴다.
    private static List<Link> create(List<Prerequisite> prerequisites, List<Hierarchy> hierarchies,
                                     List<Confusion> confusions) {
        return create(CONCEPTS, prerequisites, hierarchies, confusions);
    }

    // 장마다 들어 있는 개념까지 바꾸는 경우
    private static List<Link> create(List<ConceptRow> concepts, List<Prerequisite> prerequisites,
                                     List<Hierarchy> hierarchies, List<Confusion> confusions) {
        var names = Stream.of("빛", "확산", "물질대사", "광합성", "삼투", "세포 호흡")
                .map(name -> new Concept(name, name)).toList();
        var graph = new ConceptGraphResponse("301", "1", names, prerequisites, hierarchies, confusions,
                List.of(), List.of());
        return PriorUnitLinks.create(30, concepts, ConceptRelation.from(graph));
    }
}
