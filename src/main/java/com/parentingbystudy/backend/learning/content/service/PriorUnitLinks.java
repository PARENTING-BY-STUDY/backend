package com.parentingbystudy.backend.learning.content.service;

import com.parentingbystudy.backend.learning.content.dto.response.LearningNoteResponse.Link;
import com.parentingbystudy.backend.learning.content.repository.LearningNoteRepository.ConceptRow;

import java.util.ArrayList;
import java.util.List;

// 개념 관계(선행, 상하위, 혼동)를 정리 노트의 "이전 단원 연결"로 바꾼다. DB나 AI 서버는 부르지 않고 계산만 한다. (DOC-011)
final class PriorUnitLinks {

    private PriorUnitLinks() {
    }

    // concepts: 현재 장과 이미 공개된 이전 장의 개념 (노트의 장 순서대로 정렬된 상태)
    //           공개되지 않은 장과 뒤쪽 장은 조회(findUnlockedConcepts)에서 이미 빠져 있어 여기서 다시 거르지 않는다.
    // relations: 같은 자료 안의 개념 관계
    static List<Link> create(long currentChapterId, List<ConceptRow> concepts, List<ConceptRelation> relations) {
        // 1. 지금 배우는 장의 개념만 따로 모은다.
        List<String> currentKeys = concepts.stream()
                .filter(concept -> concept.chapterId() == currentChapterId)
                .map(ConceptRow::conceptKey)
                .toList();

        List<Link> links = new ArrayList<>();
        // 2. 이전 장의 개념을 앞 장부터 하나씩 살펴본다. 그래서 결과도 노트의 장 순서를 따른다.
        for (ConceptRow previous : concepts) {
            if (previous.chapterId() == currentChapterId) {
                continue;
            }
            // 3. 이전 장의 개념과 현재 장의 개념을 직접 잇는 관계가 있으면 연결로 추가한다.
            //    세 종류를 모두 같은 규칙으로 확인하므로, 어떤 관계든 공개된 이전 장으로만 연결된다.
            for (ConceptRelation relation : relations) {
                boolean linked = currentKeys.stream()
                        .anyMatch(key -> relation.connects(previous.conceptKey(), key));
                if (linked) {
                    // chapterId에는 회원이 돌아가서 볼 이전 장의 번호를 담는다. (DOC-API-015)
                    links.add(new Link(Long.toString(previous.chapterId()), relation.type().name(),
                            relation.description()));
                }
            }
        }
        // 4. 같은 관계가 여러 번 전달되어도 노트에는 한 번만 보여 준다. 연결이 없으면 빈 목록이다.
        //    같은 두 개념이라도 관계 종류가 다르면(예: 상하위이면서 혼동) 각각 보여 준다.
        return links.stream().distinct().toList();
    }
}
