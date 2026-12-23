package com.parentingbystudy.backend.learning.content.service;

import com.parentingbystudy.backend.learning.content.service.CurriculumPlan.Subtopic;
import com.parentingbystudy.backend.learning.content.service.CurriculumSource.Candidate;
import com.parentingbystudy.backend.learning.content.service.CurriculumSource.Concept;
import com.parentingbystudy.backend.learning.content.service.CurriculumSource.Prerequisite;
import com.parentingbystudy.backend.learning.content.service.CurriculumSource.Reason;
import com.parentingbystudy.backend.learning.content.service.CurriculumSource.Unit;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

// 소주제 구성·순서·제목 단위 테스트 (DOC-API-013)
class CurriculumPlannerTest {

    private static final List<Prerequisite> NO_PREREQUISITES = List.of();
    private static final List<Candidate> NO_CANDIDATES = List.of();

    // 1. 개념 2~4개인 단원: 단원 1개가 소주제 1개
    @Test
    void keepsUnitsWithEnoughConcepts() {
        List<Unit> units = List.of(unit("세포", "a", "b"), unit("유전", "c", "d", "e", "f"));

        assertThat(plan(units, NO_PREREQUISITES, NO_CANDIDATES)).containsExactly(
                subtopic("세포", "a", "b"),
                subtopic("유전", "c", "d", "e", "f"));
    }

    // 2. 분할 제안: 제안대로 나누고 같은 제목에는 번호
    @Test
    void splitsUnitByOverflowCandidates() {
        List<Unit> units = List.of(unit("세포", "a", "b", "c", "d", "e"));
        // 제안 없이 나누면 3개·2개이므로 2개·3개로 제안해 구분
        List<Candidate> candidates = List.of(
                new Candidate(Reason.CONCEPT_OVERFLOW, List.of("세포"), List.of("a", "b")),
                new Candidate(Reason.CONCEPT_OVERFLOW, List.of("세포"), List.of("c", "d", "e")));

        assertThat(plan(units, NO_PREREQUISITES, candidates)).containsExactly(
                subtopic("세포 (1)", "a", "b"),
                subtopic("세포 (2)", "c", "d", "e"));
    }

    // 3. 통합 제안: 여러 단원에 걸쳐도 소주제는 한 번만 생성
    @Test
    void mergesUnitsByShortageCandidate() {
        List<Unit> units = List.of(unit("세포", "a", "b"), unit("유전", "c"), unit("진화", "d", "e"));
        // 제안 없이 합치면 앞 단원(세포)이므로 뒤 단원(진화)으로 제안해 구분
        List<Candidate> candidates = List.of(
                new Candidate(Reason.CONCEPT_SHORTAGE, List.of("유전", "진화"), List.of("c", "d", "e")));

        assertThat(plan(units, NO_PREREQUISITES, candidates)).containsExactly(
                subtopic("세포", "a", "b"),
                subtopic("유전 · 진화", "c", "d", "e"));
    }

    // 4. 선행 관계 통합 제안: 개념 수가 충분하므로 받지 않음
    @Test
    void ignoresPrerequisiteLinkCandidate() {
        List<Unit> units = List.of(unit("세포", "a", "b"), unit("유전", "c", "d"));
        List<Candidate> candidates = List.of(
                new Candidate(Reason.PREREQUISITE_LINK, List.of("세포", "유전"), List.of("a", "b", "c", "d")));

        assertThat(plan(units, List.of(new Prerequisite("a", "c")), candidates)).containsExactly(
                subtopic("세포", "a", "b"),
                subtopic("유전", "c", "d"));
    }

    // 5. 개념 1개인 단원: 앞 단원과 합치고 4개를 넘으면 다시 나눔 (4+1 → 3+2)
    @Test
    void mergesSingleConceptIntoPreviousUnit() {
        List<Unit> units = List.of(unit("세포", "a", "b", "c", "d"), unit("유전", "e"));

        assertThat(plan(units, NO_PREREQUISITES, NO_CANDIDATES)).containsExactly(
                subtopic("세포", "a", "b", "c"),
                subtopic("세포 · 유전", "d", "e"));
    }

    // 6. 첫 단원의 개념이 1개: 앞 단원이 없으므로 다음 단원과 합침
    @Test
    void mergesFirstSingleConceptIntoNextUnit() {
        List<Unit> units = List.of(unit("세포", "a"), unit("유전", "b", "c"));

        assertThat(plan(units, NO_PREREQUISITES, NO_CANDIDATES)).containsExactly(
                subtopic("세포 · 유전", "a", "b", "c"));
    }

    // 7. 자료 전체 개념이 1개: 예외로 소주제 1개
    @Test
    void allowsSingleConceptDocument() {
        assertThat(plan(List.of(unit("세포", "a")), NO_PREREQUISITES, NO_CANDIDATES))
                .containsExactly(subtopic("세포", "a"));
    }

    // 8. 소주제 순서: 먼저 배울 개념이 든 소주제가 앞
    @Test
    void ordersSubtopicsByPrerequisite() {
        List<Unit> units = List.of(unit("세포", "a", "b"), unit("유전", "c", "d"));

        assertThat(plan(units, List.of(new Prerequisite("c", "a")), NO_CANDIDATES)).containsExactly(
                subtopic("유전", "c", "d"),
                subtopic("세포", "a", "b"));
    }

    // 9. 소주제 안의 개념 순서: 먼저 배울 개념이 앞
    @Test
    void ordersConceptsInSubtopicByPrerequisite() {
        List<Unit> units = List.of(unit("세포", "a", "b", "c"));

        assertThat(plan(units, List.of(new Prerequisite("c", "a")), NO_CANDIDATES))
                .containsExactly(subtopic("세포", "b", "c", "a"));
    }

    // 10. 선행 관계 순환(세포 → 유전 → 진화 → 세포): 원문 순서 유지
    @Test
    void keepsSourceOrderWhenPrerequisitesAreCyclic() {
        List<Unit> units = List.of(unit("세포", "a", "b"), unit("유전", "c", "d"), unit("진화", "e", "f"));
        List<Prerequisite> prerequisites = List.of(
                new Prerequisite("a", "c"), new Prerequisite("c", "e"), new Prerequisite("e", "a"));

        assertThat(plan(units, prerequisites, NO_CANDIDATES))
                .extracting(Subtopic::title)
                .containsExactly("세포", "유전", "진화");
    }

    // 11. 단원 3개 이상을 합친 제목: "첫 단원 외 N"
    @Test
    void shortensTitleOfThreeUnits() {
        List<Unit> units = List.of(unit("세포", "a"), unit("유전", "b"), unit("진화", "c"));
        List<Candidate> candidates = List.of(
                new Candidate(Reason.CONCEPT_SHORTAGE, List.of("세포", "유전", "진화"), List.of("a", "b", "c")));

        assertThat(plan(units, NO_PREREQUISITES, candidates))
                .containsExactly(subtopic("세포 외 2", "a", "b", "c"));
    }

    // 12. 이은 제목 길이: 40자까지 그대로, 41자부터 "첫 단원 외 1"
    @Test
    void shortensJoinedTitleOverFortyCharacters() {
        // 구분자 " · "가 3자이므로 20 + 3 + 17 = 40자
        String first = "가".repeat(20);
        String fits = "나".repeat(17);
        String tooLong = "나".repeat(18);

        assertThat(plan(List.of(unit(first, "a"), unit(fits, "b")), NO_PREREQUISITES, NO_CANDIDATES))
                .containsExactly(subtopic(first + " · " + fits, "a", "b"));
        assertThat(plan(List.of(unit(first, "a"), unit(tooLong, "b")), NO_PREREQUISITES, NO_CANDIDATES))
                .containsExactly(subtopic(first + " 외 1", "a", "b"));
    }

    // 13. 제목 없는 단원: 임시 제목 대신 소주제의 첫 개념 이름
    @Test
    void usesFirstConceptNameForUntitledUnit() {
        List<Unit> units = List.of(new Unit("unit-1", "제목 없음 1", true, List.of("a", "b")));

        assertThat(plan(units, NO_PREREQUISITES, NO_CANDIDATES))
                .containsExactly(subtopic("a 이름", "a", "b"));
    }

    // 14. 개념 없는 단원은 제외, 개념이 하나도 없으면 빈 결과
    @Test
    void skipsUnitsWithoutConcepts() {
        Unit emptyUnit = unit("머리말");

        assertThat(plan(List.of(emptyUnit, unit("세포", "a", "b")), NO_PREREQUISITES, NO_CANDIDATES))
                .containsExactly(subtopic("세포", "a", "b"));
        assertThat(plan(List.of(emptyUnit), NO_PREREQUISITES, NO_CANDIDATES)).isEmpty();
    }

    // 15. 순환 밖 항목은 선행 관계대로: 순환(유전 → 세포 → 진화 → 유전)이 머리말보다 먼저
    @Test
    void ordersCycleAsOneGroup() {
        List<Unit> units = List.of(
                unit("머리말", "x1", "x2"), unit("유전", "a", "a2"), unit("진화", "b", "b2"), unit("세포", "c", "c2"));
        List<Prerequisite> prerequisites = List.of(
                new Prerequisite("a", "c"), new Prerequisite("c", "b"), new Prerequisite("b", "a"),
                new Prerequisite("a", "x1"));

        assertThat(plan(units, prerequisites, NO_CANDIDATES))
                .extracting(Subtopic::title)
                .containsExactly("유전", "진화", "세포", "머리말");
    }

    // 16. 소주제 사이에서 풀 수 없는 선행 관계(a → c → b): 순서는 원문대로, 위반으로 반환
    @Test
    void findsViolatedPrerequisites() {
        List<Unit> units = List.of(unit("세포", "a", "b"), unit("유전", "c", "d"));
        List<Prerequisite> prerequisites = List.of(new Prerequisite("a", "c"), new Prerequisite("c", "b"));
        List<Concept> concepts = units.stream()
                .flatMap(unit -> unit.conceptKeys().stream())
                .map(key -> new Concept(key, key + " 이름"))
                .toList();

        CurriculumPlan plan = CurriculumPlanner.plan(new CurriculumSource(concepts, prerequisites, units, NO_CANDIDATES));

        assertThat(plan.subtopics()).containsExactly(subtopic("세포", "a", "b"), subtopic("유전", "c", "d"));
        assertThat(CurriculumPlanner.findViolations(plan, prerequisites))
                .containsExactly(new Prerequisite("c", "b"));
    }

    // 17. 어느 단원에도 없는 개념(z)은 구성에서 빠지고, 빠진 개념으로 반환
    @Test
    void findsConceptsMissingFromUnits() {
        List<Unit> units = List.of(unit("세포", "a", "b"));
        List<Concept> concepts = List.of(new Concept("a", "a 이름"), new Concept("z", "z 이름"), new Concept("b", "b 이름"));
        CurriculumSource source = new CurriculumSource(concepts, NO_PREREQUISITES, units, NO_CANDIDATES);

        CurriculumPlan plan = CurriculumPlanner.plan(source);

        assertThat(plan.subtopics()).containsExactly(subtopic("세포", "a", "b"));
        assertThat(CurriculumPlanner.findMissingConcepts(plan, source)).containsExactly("z");
    }

    // 단원에 든 개념으로 개념 목록을 만들어 실행 (개념 이름: "키 이름")
    private static List<Subtopic> plan(List<Unit> units, List<Prerequisite> prerequisites,
                                       List<Candidate> candidates) {
        List<Concept> concepts = units.stream()
                .flatMap(unit -> unit.conceptKeys().stream())
                .map(key -> new Concept(key, key + " 이름"))
                .toList();
        return CurriculumPlanner.plan(new CurriculumSource(concepts, prerequisites, units, candidates)).subtopics();
    }

    // 단원 키는 제목과 같게 사용
    private static Unit unit(String title, String... conceptKeys) {
        return new Unit(title, title, false, List.of(conceptKeys));
    }

    private static Subtopic subtopic(String title, String... conceptKeys) {
        return new Subtopic(title, List.of(conceptKeys));
    }
}