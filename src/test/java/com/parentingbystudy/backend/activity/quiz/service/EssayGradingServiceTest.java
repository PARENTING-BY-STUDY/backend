package com.parentingbystudy.backend.activity.quiz.service;

import com.parentingbystudy.backend.activity.quiz.entity.Question;
import com.parentingbystudy.backend.activity.quiz.entity.SlotQuestion;
import com.parentingbystudy.backend.integration.ai.dto.EssayGradingRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EssayGradingServiceTest {

    private final EssayGradingService service = new EssayGradingService();

    private static final String MODEL = "엽록체는 광합성이 일어나는 세포 소기관이다.";
    private static final String[] KEYWORDS = {"광합성", "세포 소기관"};

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "\t\n", "ㅋㅋㅋ", " ㅎㅎㅎ ", "???"})
    void rejectsOnlyBlankOrListedMeaninglessInputs(String answer) {
        var assessment = service.assess(answer, MODEL, KEYWORDS);
        assertThat(assessment.decision()).isEqualTo(EssayGradingService.Decision.INCORRECT);
        assertThat(assessment.matchedKeywords()).isEmpty();
    }

    @Test
    void acceptsModelAnswerWithWhitespaceAndOptionalFinalPeriod() {
        String[] keywords = {"광합성", "세포  소기관", null, "광합성", " "};
        var assessment = service.assess("  엽록체는 광합성이 일어나는 세포\t소기관이다  ", MODEL, keywords);
        assertThat(assessment.decision()).isEqualTo(EssayGradingService.Decision.CORRECT);
        assertThat(assessment.matchedKeywords()).containsExactly("광합성", "세포 소기관");
    }

    // 핵심어가 일치해도 부정문, 단어 나열, 추가 설명은 의미를 확인해야 한다.
    @ParameterizedTest
    @ValueSource(strings = {
            "엽록체는 광합성이 일어나는 세포 소기관이 아니다.",
            "광합성, 세포 소기관",
            "식물 세포에서 빛으로 양분을 만드는 기관이다.",
            "엽록체에서 광합성이 일어난다.",
            "엽록체는 광합성이 일어나는 세포 소기관이다. ㅋㅋㅋ",
            "엽록체는 광합성이 일어나는 세포 소기관이다.."
    })
    void defersAmbiguousAnswersToAi(String answer) {
        assertThat(service.assess(answer, MODEL, KEYWORDS).decision())
                .isEqualTo(EssayGradingService.Decision.NEEDS_AI);
    }

    @Test
    void defersExactAnswerWhenKeywordsAreMissingOrIncomplete() {
        assertThat(service.assess(MODEL, MODEL, null).decision())
                .isEqualTo(EssayGradingService.Decision.NEEDS_AI);
        assertThat(service.assess(MODEL, MODEL, new String[]{"", "  "}).decision())
                .isEqualTo(EssayGradingService.Decision.NEEDS_AI);
        assertThat(service.assess(MODEL, MODEL, new String[]{"광합성", "녹색"}).decision())
                .isEqualTo(EssayGradingService.Decision.NEEDS_AI);
    }

    // 답안에 포함된 핵심어만 반환하고 중복되거나 비어 있는 항목은 제외한다.
    @Test
    void returnsDistinctMatchedKeywords() {
        String[] keywords = {"예외", "조건", "규칙", "예외", null, "", " "};

        var matched = service.assess("예외 조건이 있다.", "예시", keywords).matchedKeywords();

        assertThat(matched).containsExactly("예외", "조건");
    }

    // 등록된 핵심어가 없으면 대조 결과는 빈 목록이다.
    @Test
    void returnsEmptyListWhenKeywordsAreMissing() {
        assertThat(service.assess("답안", "예시", null).matchedKeywords()).isEmpty();
        assertThat(service.assess("답안", "예시", new String[0]).matchedKeywords()).isEmpty();
    }

    // 일치하는 핵심어가 없어도 이 단계에서 오답으로 확정하지 않는다.
    @Test
    void returnsEmptyListWhenNoKeywordsMatch() {
        String[] keywords = {"예외", "조건"};

        assertThat(service.assess("일반 규칙", "예시", keywords).matchedKeywords()).isEmpty();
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
