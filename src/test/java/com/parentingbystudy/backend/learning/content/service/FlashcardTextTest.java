package com.parentingbystudy.backend.learning.content.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

// 문답 칸의 글을 카드 앞면·뒷면으로 나누는 규칙 (AI-API-003)
class FlashcardTextTest {

    @Test
    void splitsQuestionAndAnswer() {
        assertCard("광합성 장소 → 엽록체", "광합성 장소", "엽록체");
        assertCard("  ATP란? -> 에너지 저장 물질이다.  ", "ATP란?", "에너지 저장 물질이다.");
        assertCard("Q: 물질대사란? → A: 모든 화학 반응이다.", "물질대사란?", "모든 화학 반응이다.");
        assertCard("Q: 물질대사란?\nA: 모든 화학 반응이다.", "물질대사란?", "모든 화학 반응이다.");
        assertCard("Q. 물질대사란? A. 모든 화학 반응이다.", "물질대사란?", "모든 화학 반응이다.");
        assertCard("물질대사란?\n모든 화학 반응이다.", "물질대사란?", "모든 화학 반응이다.");
    }

    // 화살표가 여러 개여도 질문과 답의 내용이 잘리지 않아야 한다.
    @Test
    void keepsArrowsInsideQuestionOrAnswer() {
        assertCard("ADP → ATP 반응의 이름은? → 인산화", "ADP → ATP 반응의 이름은?", "인산화");
        assertCard("세포 호흡 순서 → 해당 과정 → TCA 회로", "세포 호흡 순서", "해당 과정 → TCA 회로");
    }

    // "Q:"와 "A:" 표시가 있으면 질문이나 답 안의 화살표보다 표시를 먼저 보고 나눈다.
    @Test
    void splitsByLabelsBeforeArrows() {
        // 물음표 없는 질문 안에 화살표가 있는 경우. 화살표를 먼저 보면 앞면이 "A"로 잘린다.
        assertCard("Q: A → B\nA: C", "A → B", "C");
        assertCard("Q: ADP → ATP 반응의 이름 A: 인산화", "ADP → ATP 반응의 이름", "인산화");
        // "A:" 바로 앞의 화살표는 구분 기호이므로 앞면 끝에 남지 않아야 한다.
        assertCard("Q: 질문 → A: 답", "질문", "답");
        assertCard("Q: A → B -> A: C", "A → B", "C");
        // 답 안에 물음표와 화살표가 있어도 답을 질문으로 가져오지 않는다.
        assertCard("Q: 뜻은?\nA: 가? → 나", "뜻은?", "가? → 나");
    }

    // 질문 속 "비타민 A."의 A는 답 표시가 아니다.
    @Test
    void doesNotTreatLetterInsideQuestionAsAnswerLabel() {
        assertCard("Q: 비타민 A. 의 역할은? → 시력 유지", "비타민 A. 의 역할은?", "시력 유지");
        assertCard("Q: 비타민 A. 의 역할 → 시력 유지", "비타민 A. 의 역할", "시력 유지");
    }

    // 답이나 질문을 지어낼 수 없으므로 카드로 만들지 않는다.
    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "구분 기호가 없는 글", "질문만 있음? →", "→ 답만 있음", "Q: → A:", "Q: 질문 → A:",
            "Q: A → B\nA:"})
    void skipsTextThatCannotBeSplit(String content) {
        assertEquals(Optional.empty(), FlashcardText.parse(content));
    }

    private static void assertCard(String content, String term, String meaning) {
        assertEquals(Optional.of(new FlashcardText(term, meaning)), FlashcardText.parse(content));
    }
}
