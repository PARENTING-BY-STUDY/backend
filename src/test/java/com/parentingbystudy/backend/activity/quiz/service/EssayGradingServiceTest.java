package com.parentingbystudy.backend.activity.quiz.service;

import com.parentingbystudy.backend.activity.quiz.entity.Question;
import com.parentingbystudy.backend.activity.quiz.entity.SlotQuestion;
import com.parentingbystudy.backend.integration.ai.dto.EssayGradingRequest;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EssayGradingServiceTest {

    private final EssayGradingService service = new EssayGradingService();

    // AI 호출 없이 오답으로 확정할 빈 문자열을 구분한다. (ACT-API-005)
    // 빈 문자열과 공백만 있는 답안은 AI 채점을 건너뛴다.
    @Test
    void skipsAiGradingForBlankAnswers() {
        assertThat(service.requiresAiGrading("")).isFalse();
        assertThat(service.requiresAiGrading("   ")).isFalse();
        assertThat(service.requiresAiGrading("\t\n")).isFalse();
    }

    // 앞뒤에 공백이 있어도 내용이 있는 답안은 AI 채점 대상으로 분류한다.
    @Test
    void requiresAiGradingForNonBlankAnswers() {
        assertThat(service.requiresAiGrading("정답 예시")).isTrue();
        assertThat(service.requiresAiGrading("  정답 예시  ")).isTrue();
    }

    // 답안에 포함된 핵심어만 반환하고 중복되거나 비어 있는 항목은 제외한다.
    @Test
    void returnsDistinctMatchedKeywords() {
        String[] keywords = {"예외", "조건", "규칙", "예외", null, "", " "};

        var matched = service.findMatchedKeywords("예외 조건이 있다.", keywords);

        assertThat(matched).containsExactly("예외", "조건");
    }

    // 등록된 핵심어가 없으면 대조 결과는 빈 목록이다.
    @Test
    void returnsEmptyListWhenKeywordsAreMissing() {
        assertThat(service.findMatchedKeywords("답안", null)).isEmpty();
        assertThat(service.findMatchedKeywords("답안", new String[0])).isEmpty();
    }

    // 일치하는 핵심어가 없어도 이 단계에서 오답으로 확정하지 않는다.
    @Test
    void returnsEmptyListWhenNoKeywordsMatch() {
        String[] keywords = {"예외", "조건"};

        assertThat(service.findMatchedKeywords("일반 규칙", keywords)).isEmpty();
    }

    // 원본 문항이 수정돼도 출제 당시 저장한 모범 답안과 채점 기준을 사용한다. (AI-API-007)
    @Test
    void createsGradingRequestWithIssuedSnapshot() {
        SlotQuestion slotQuestion = mock(SlotQuestion.class);
        Question question = mock(Question.class);

        when(slotQuestion.getSlotQuestionId()).thenReturn(101L);
        when(slotQuestion.getOriginalQuestionId()).thenReturn(7L);
        when(slotQuestion.getPromptAtIssue()).thenReturn("예외 조건이 있으면 어떻게 되는가?");
        when(question.getQuestionId()).thenReturn(7L);

        // 현재 원본의 내용과 출제 당시 기준을 다르게 설정해 어느 쪽을 사용하는지 확인한다.
        when(question.getModelAnswer()).thenReturn("수정된 모범 답안");
        when(question.getKeywords()).thenReturn(new String[]{"수정된 핵심어"});
        when(question.getGradingCriteria()).thenReturn("수정된 채점 기준");

        var request = service.createGradingRequest(
                slotQuestion, question, "일반 규칙이 제외된다.",
                "일반 규칙이 적용되지 않는다.",
                new String[]{"예외 조건", "일반 규칙"},
                "규칙의 적용 제외를 설명해야 한다.");

        assertThat(request).isEqualTo(new EssayGradingRequest(
                "101",
                "예외 조건이 있으면 어떻게 되는가?",
                "일반 규칙이 제외된다.",
                "일반 규칙이 적용되지 않는다.",
                List.of("예외 조건", "일반 규칙"),
                "규칙의 적용 제외를 설명해야 한다."
        ));
    }

    // 등록된 핵심어가 없어도 AI 요청에는 빈 목록을 전달한다.
    @Test
    void usesEmptyListWhenKeywordsAreMissing() {
        SlotQuestion slotQuestion = mock(SlotQuestion.class);
        Question question = mock(Question.class);

        when(slotQuestion.getSlotQuestionId()).thenReturn(101L);
        when(slotQuestion.getOriginalQuestionId()).thenReturn(7L);
        when(slotQuestion.getPromptAtIssue()).thenReturn("출제 당시 문항");
        when(question.getQuestionId()).thenReturn(7L);

        var request = service.createGradingRequest(
                slotQuestion, question, "제출 답안", "모범 답안", null, "채점 기준");

        assertThat(request.keywords()).isEmpty();
    }

    // 출제 문항과 원본 문항이 다르면 AI 요청을 만들기 전에 중단한다.
    @Test
    void rejectsMismatchedOriginalQuestion() {
        SlotQuestion slotQuestion = mock(SlotQuestion.class);
        Question question = mock(Question.class);

        when(slotQuestion.getOriginalQuestionId()).thenReturn(7L);
        when(question.getQuestionId()).thenReturn(8L);

        assertThatThrownBy(() -> service.createGradingRequest(
                slotQuestion, question, "제출 답안", "모범 답안", new String[0], "채점 기준"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("출제 문항과 원본 문항이 일치하지 않습니다.");
    }
}