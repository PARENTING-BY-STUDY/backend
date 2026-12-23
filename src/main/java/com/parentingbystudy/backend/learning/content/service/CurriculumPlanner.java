package com.parentingbystudy.backend.learning.content.service;

import com.parentingbystudy.backend.learning.content.service.CurriculumPlan.Subtopic;
import com.parentingbystudy.backend.learning.content.service.CurriculumSource.Candidate;
import com.parentingbystudy.backend.learning.content.service.CurriculumSource.Concept;
import com.parentingbystudy.backend.learning.content.service.CurriculumSource.Prerequisite;
import com.parentingbystudy.backend.learning.content.service.CurriculumSource.Reason;
import com.parentingbystudy.backend.learning.content.service.CurriculumSource.Unit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.stream.Collectors;

// 자료 분석 결과로 소주제 구성·순서·제목 확정 (DOC-API-013)
final class CurriculumPlanner {

    private static final int MIN_CONCEPTS = 2;
    private static final int MAX_CONCEPTS = 4;
    private static final int MAX_JOINED_TITLE_LENGTH = 40;

    private CurriculumPlanner() {
    }

    static CurriculumPlan plan(CurriculumSource source) {
        Set<Prerequisite> prerequisites = Set.copyOf(source.prerequisites());

        List<List<String>> groups = groupByUnit(source);
        groups = adjustSize(groups, prerequisites);
        groups = sort(groups, (before, after) -> isLinked(before, after, prerequisites));

        return new CurriculumPlan(addTitles(groups, source));
    }

    // 원 단원대로 묶되, 채택한 제안이 있는 단원은 제안대로 묶음
    private static List<List<String>> groupByUnit(CurriculumSource source) {
        List<List<String>> groups = new ArrayList<>();
        Set<Candidate> used = new HashSet<>();

        for (Unit unit : source.units()) {
            // 개념 수가 충분한 단원은 선행 관계로 이어져도 합치지 않음
            List<Candidate> accepted = source.candidates().stream()
                    .filter(candidate -> candidate.reason() != Reason.PREREQUISITE_LINK)
                    .filter(candidate -> candidate.unitKeys().contains(unit.key()))
                    .toList();

            if (accepted.isEmpty() && !unit.conceptKeys().isEmpty()) {
                groups.add(unit.conceptKeys());
            }
            for (Candidate candidate : accepted) {
                // 통합 제안은 여러 단원에 걸치므로 한 번만 추가
                if (used.add(candidate)) {
                    groups.add(candidate.conceptKeys());
                }
            }
        }
        return groups;
    }

    // 소주제당 개념 2~4개로 조정 (1개: 앞 단원과 통합, 4개 초과: 분할)
    private static List<List<String>> adjustSize(List<List<String>> groups, Set<Prerequisite> prerequisites) {
        List<List<String>> result = new ArrayList<>();
        List<String> waiting = List.of();

        for (List<String> group : groups) {
            List<String> current = join(waiting, group);
            waiting = List.of();

            if (current.size() < MIN_CONCEPTS) {
                // 앞 묶음이 없으면 다음 묶음과 합침
                if (result.isEmpty()) {
                    waiting = current;
                    continue;
                }
                current = join(result.removeLast(), current);
            }
            List<String> sorted = sort(current,
                    (before, after) -> prerequisites.contains(new Prerequisite(before, after)));
            result.addAll(divide(sorted));
        }

        // 자료 전체 개념이 1개면 예외로 소주제 1개
        if (!waiting.isEmpty()) {
            result.add(waiting);
        }
        return result;
    }

    // 최대 개수를 넘지 않게 고르게 나눔 (ex: 5개 → 3개, 2개)
    private static List<List<String>> divide(List<String> concepts) {
        int parts = Math.ceilDiv(concepts.size(), MAX_CONCEPTS);
        List<List<String>> result = new ArrayList<>();
        int start = 0;
        for (int part = 0; part < parts; part++) {
            int end = start + Math.ceilDiv(concepts.size() - start, parts - part);
            result.add(concepts.subList(start, end));
            start = end;
        }
        return result;
    }

    // 선행 관계대로 정렬. 순환하는 항목은 원문 순서로 붙여 둔다.
    private static <T> List<T> sort(List<T> items, BiPredicate<T, T> comesBefore) {
        List<List<T>> remaining = groupCycles(items, comesBefore);
        List<T> sorted = new ArrayList<>();
        while (!remaining.isEmpty()) {
            // 순환을 한 그룹으로 묶었기에 앞에 올 그룹이 항상 있다.
            int next = 0;
            while (hasBefore(remaining, next, comesBefore)) {
                next++;
            }
            sorted.addAll(remaining.remove(next));
        }
        return sorted;
    }

    // 순환하는 항목을 한 그룹으로 묶음. 나머지는 혼자 한 그룹
    // (ex: [X, A, B, C] → [X], [A, B, C])
    private static <T> List<List<T>> groupCycles(List<T> items, BiPredicate<T, T> comesBefore) {
        int size = items.size();
        // reaches[from][to]: from을 to보다 먼저 배워야 할 시 true
        boolean[][] reaches = new boolean[size][size];
        for (int from = 0; from < size; from++) {
            for (int to = 0; to < size; to++) {
                reaches[from][to] = from != to && comesBefore.test(items.get(from), items.get(to));
            }
        }
        // a → b, b → c면 a → c (거쳐서 닿는 것까지 표시)
        for (int via = 0; via < size; via++) {
            for (int from = 0; from < size; from++) {
                for (int to = 0; to < size; to++) {
                    reaches[from][to] |= reaches[from][via] && reaches[via][to];
                }
            }
        }

        List<List<T>> groups = new ArrayList<>();
        boolean[] grouped = new boolean[size];
        for (int first = 0; first < size; first++) {
            if (grouped[first]) {
                continue;
            }
            // 서로 닿으면 같은 순환. 원문 순서대로 담음
            List<T> group = new ArrayList<>();
            for (int other = first; other < size; other++) {
                if (other == first || (reaches[first][other] && reaches[other][first])) {
                    group.add(items.get(other));
                    grouped[other] = true;
                }
            }
            groups.add(group);
        }
        return groups;
    }
    // 이 그룹 앞에 와야 할 그룹이 남아 있으면 true
    private static <T> boolean hasBefore(List<List<T>> groups, int index, BiPredicate<T, T> comesBefore) {
        List<T> target = groups.get(index);
        return groups.stream()
                .filter(group -> group != target)
                .anyMatch(group -> group.stream()
                        .anyMatch(before -> target.stream().anyMatch(after -> comesBefore.test(before, after))));
    }

    // 먼저 배울 개념이 뒤에 놓인 선행 관계를 찾음 (경고 로그용)
    static List<Prerequisite> findViolations(CurriculumPlan plan, List<Prerequisite> prerequisites) {
        List<String> order = plan.subtopics().stream()
                .flatMap(subtopic -> subtopic.conceptKeys().stream())
                .toList();
        return prerequisites.stream()
                .filter(link -> order.contains(link.beforeKey()) && order.contains(link.afterKey()))
                .filter(link -> order.indexOf(link.beforeKey()) > order.indexOf(link.afterKey()))
                .toList();
    }

    // 어느 소주제에도 들지 않은 개념 (경고 로그용)
    static List<String> findMissingConcepts(CurriculumPlan plan, CurriculumSource source) {
        Set<String> planned = plan.subtopics().stream()
                .flatMap(subtopic -> subtopic.conceptKeys().stream())
                .collect(Collectors.toSet());
        return source.concepts().stream()
                .map(Concept::key)
                .filter(key -> !planned.contains(key))
                .toList();
    }

    private static boolean isLinked(List<String> before, List<String> after, Set<Prerequisite> prerequisites) {
        return prerequisites.stream()
                .anyMatch(link -> before.contains(link.beforeKey()) && after.contains(link.afterKey()));
    }

    private static List<Subtopic> addTitles(List<List<String>> groups, CurriculumSource source) {
        Map<String, String> conceptNames = source.concepts().stream()
                .collect(Collectors.toMap(Concept::key, Concept::name));
        List<String> titles = groups.stream()
                .map(group -> createTitle(group, source.units(), conceptNames))
                .toList();

        List<Subtopic> subtopics = new ArrayList<>();
        for (int i = 0; i < groups.size(); i++) {
            String title = titles.get(i);
            // 같은 제목이 여러 개면 순서대로 번호를 붙임
            if (Collections.frequency(titles, title) > 1) {
                title += " (" + (Collections.frequency(titles.subList(0, i), title) + 1) + ")";
            }
            subtopics.add(new Subtopic(title, groups.get(i)));
        }
        return subtopics;
    }

    // 개념이 속한 원 단원 제목 사용
    private static String createTitle(List<String> group, List<Unit> units, Map<String, String> conceptNames) {
        List<String> names = new ArrayList<>();
        for (Unit unit : units) {
            List<String> included = group.stream().filter(unit.conceptKeys()::contains).toList();
            if (!included.isEmpty()) {
                // 제목 없는 단원은 첫 개념 이름
                names.add(unit.titleMissing() ? conceptNames.get(included.getFirst()) : unit.title());
            }
        }

        String joined = String.join(" · ", names);
        if (names.size() == 1 || (names.size() == 2 && joined.length() <= MAX_JOINED_TITLE_LENGTH)) {
            return joined;
        }
        return names.getFirst() + " 외 " + (names.size() - 1);
    }

    private static List<String> join(List<String> first, List<String> second) {
        List<String> joined = new ArrayList<>(first);
        joined.addAll(second);
        return joined;
    }
}
