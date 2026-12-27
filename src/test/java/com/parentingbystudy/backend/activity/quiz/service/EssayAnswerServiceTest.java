package com.parentingbystudy.backend.activity.quiz.service;

import com.parentingbystudy.backend.activity.quiz.dto.request.EssayAnswerRequest;
import com.parentingbystudy.backend.activity.quiz.entity.Question;
import com.parentingbystudy.backend.activity.quiz.entity.SlotQuestion;
import com.parentingbystudy.backend.activity.quiz.service.EssayAnswerService.GradingStatus;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.integration.ai.client.EssayGradingClient;
import com.parentingbystudy.backend.integration.ai.dto.EssayGradingRequest;
import com.parentingbystudy.backend.integration.ai.dto.EssayGradingResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class EssayAnswerServiceTest {

    private final EssayGradingClient gradingClient = mock(EssayGradingClient.class);
    private final EssayAnswerService service =
            new EssayAnswerService(new EssayGradingService(), gradingClient);

    private final SlotQuestion slotQuestion = mock(SlotQuestion.class);
    private final Question question = mock(Question.class);

    // 빈 문자열과 공백만 있는 답안은 AI를 호출하지 않고 오답으로 확정한다. (ACT-API-005)
    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "\t\n"})
    void rejectsBlankAnswerWithoutCallingAi(String answer) {
        var grade = service.gradeAnswer(slotQuestion, question, new EssayAnswerRequest(answer));

        assertThat(grade.status()).isEqualTo(GradingStatus.INCORRECT);
        assertThat(grade.reason()).isEqualTo("빈 답안");
        assertThat(grade.matchedKeywords()).isEmpty();
        verifyNoInteractions(gradingClient);
    }

    // 핵심어가 모두 포함돼도 문장의 의미가 반대라면 AI의 오답 판정을 따른다.
    @Test
    void acceptsAiRejectionWhenAllKeywordsMatch() {
        String answer = "예외 조건이 있어도 일반 규칙이 적용된다.";
        var request = prepareRequest(answer, "예외 조건", "일반 규칙");
        when(gradingClient.grade(request))
                .thenReturn(new EssayGradingResponse("101", false, "규칙 적용 여부가 반대임"));

        var grade = service.gradeAnswer(slotQuestion, question, new EssayAnswerRequest(answer));

        assertThat(grade.status()).isEqualTo(GradingStatus.INCORRECT);
        assertThat(grade.reason()).isEqualTo("규칙 적용 여부가 반대임");
        assertThat(grade.matchedKeywords()).containsExactly("예외 조건", "일반 규칙");
        verify(gradingClient).grade(request);
    }

    // 핵심어가 일부만 일치해도 등록된 핵심어 전체를 AI에 전달한다.
    @Test
    void sendsAllKeywordsWhenOnlySomeMatch() {
        String answer = "예외 조건이 있으면 보통의 규정은 적용되지 않는다.";
        var request = prepareRequest(answer, "예외 조건", "일반 규칙");
        when(gradingClient.grade(request))
                .thenReturn(new EssayGradingResponse("101", true, "적용 제외를 설명함"));

        var grade = service.gradeAnswer(slotQuestion, question, new EssayAnswerRequest(answer));

        assertThat(grade.status()).isEqualTo(GradingStatus.CORRECT);
        assertThat(grade.matchedKeywords()).containsExactly("예외 조건");
        verify(gradingClient).grade(request);
    }

    // 핵심어를 다른 표현으로 풀어 쓴 답안도 AI가 정답으로 인정할 수 있다.
    @Test
    void acceptsAiApprovalWhenNoKeywordsMatch() {
        String answer = "특별한 사정이 있으면 보통의 규정은 적용되지 않는다.";
        var request = prepareRequest(answer, "예외 조건", "일반 규칙");
        when(gradingClient.grade(request))
                .thenReturn(new EssayGradingResponse("101", true, "같은 의미로 설명함"));

        var grade = service.gradeAnswer(slotQuestion, question, new EssayAnswerRequest(answer));

        assertThat(grade.status()).isEqualTo(GradingStatus.CORRECT);
        assertThat(grade.matchedKeywords()).isEmpty();
        verify(gradingClient).grade(request);
    }

    // 문항에 등록된 핵심어가 없어도 내용이 있는 답안은 AI에 전달한다.
    @Test
    void callsAiWhenNoKeywordsAreRegistered() {
        String answer = "일반 규칙이 적용되지 않는다.";
        var request = prepareRequest(answer);
        when(gradingClient.grade(request))
                .thenReturn(new EssayGradingResponse("101", true, "모범 답안과 일치함"));

        var grade = service.gradeAnswer(slotQuestion, question, new EssayAnswerRequest(answer));

        assertThat(grade.status()).isEqualTo(GradingStatus.CORRECT);
        assertThat(grade.matchedKeywords()).isEmpty();
        verify(gradingClient).grade(request);
    }

    // 422 판정 불가는 오답과 구분해 보상·페널티 없이 종료할 수 있게 한다. (AI-API-007)
    @Test
    void returnsUngradableWhenAiCannotJudge() {
        String answer = "예외 조건에 따라 다르다.";
        var request = prepareRequest(answer, "예외 조건");
        when(gradingClient.grade(request))
                .thenThrow(new BusinessException(ErrorCode.AI_INPUT_UNPROCESSABLE));

        var grade = service.gradeAnswer(slotQuestion, question, new EssayAnswerRequest(answer));

        assertThat(grade.status()).isEqualTo(GradingStatus.UNGRADABLE);
        assertThat(grade.reason()).isEqualTo("AI 판정 불가");
        assertThat(grade.matchedKeywords()).containsExactly("예외 조건");
    }

    // 클라이언트가 재시도를 모두 소진하면 호출한 쪽에 장애를 그대로 전달한다.
    @Test
    void propagatesAiServiceUnavailable() {
        String answer = "일반 규칙이 적용되지 않는다.";
        var request = prepareRequest(answer, "일반 규칙");
        var exception = new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE);
        when(gradingClient.grade(request)).thenThrow(exception);

        assertThatThrownBy(() ->
                service.gradeAnswer(slotQuestion, question, new EssayAnswerRequest(answer)))
                .isSameAs(exception);
    }

    // 출제 문항과 원본 문항을 연결하고 AI에 전달할 요청의 기댓값을 만든다.
    private EssayGradingRequest prepareRequest(String answer, String... keywords) {
        when(slotQuestion.getSlotQuestionId()).thenReturn(101L);
        when(slotQuestion.getOriginalQuestionId()).thenReturn(7L);
        when(slotQuestion.getPromptAtIssue()).thenReturn("예외 조건이 있으면 어떻게 되는가?");
        when(question.getQuestionId()).thenReturn(7L);
        when(question.getModelAnswer()).thenReturn("일반 규칙이 적용되지 않는다.");
        when(question.getKeywords()).thenReturn(keywords);
        when(question.getGradingCriteria()).thenReturn("규칙의 적용 제외를 설명해야 한다.");

        return new EssayGradingRequest(
                "101",
                "예외 조건이 있으면 어떻게 되는가?",
                answer,
                "일반 규칙이 적용되지 않는다.",
                List.of(keywords),
                "규칙의 적용 제외를 설명해야 한다."
        );
    }
}