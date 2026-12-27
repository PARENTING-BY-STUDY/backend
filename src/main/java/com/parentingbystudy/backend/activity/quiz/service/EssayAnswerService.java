package com.parentingbystudy.backend.activity.quiz.service;

import com.parentingbystudy.backend.activity.quiz.dto.request.EssayAnswerRequest;
import com.parentingbystudy.backend.activity.quiz.entity.Question;
import com.parentingbystudy.backend.activity.quiz.entity.SlotQuestion;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.integration.ai.client.EssayGradingClient;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class EssayAnswerService {

    private final EssayGradingService gradingService;
    private final EssayGradingClient gradingClient;

    // 제출 검증을 마친 답안을 채점한다. AI 응답을 기다리는 동안 DB 잠금을 유지하지 않는다.
    public Grade gradeAnswer(
            SlotQuestion slotQuestion, Question question, EssayAnswerRequest request) {

        String answer = request.answer();

        // 팀 협의 전까지 공백만 입력한 답안도 빈 문자열과 같이 처리한다. (ACT-API-005)
        if (!gradingService.requiresAiGrading(answer)) {
            return new Grade(GradingStatus.INCORRECT, "빈 답안", List.of());
        }

        // 핵심어가 모두 일치해도 의미가 반대일 수 있어 AI에 최종 판정을 맡긴다.
        List<String> matchedKeywords = gradingService.findMatchedKeywords(
                answer, question.getKeywords());
        var gradingRequest = gradingService.createGradingRequest(slotQuestion, question, answer);

        try {
            var response = gradingClient.grade(gradingRequest);
            GradingStatus status = response.correct()
                    ? GradingStatus.CORRECT
                    : GradingStatus.INCORRECT;

            return new Grade(status, response.reason(), matchedKeywords);
        } catch (BusinessException exception) {
            // 판정 불가는 보상·페널티 없이 종료할 수 있도록 오답과 구분한다. (AI-API-007)
            if (exception.getErrorCode() == ErrorCode.AI_INPUT_UNPROCESSABLE) {
                return new Grade(GradingStatus.UNGRADABLE, "AI 판정 불가", matchedKeywords);
            }

            // 일시 장애 등은 호출한 쪽에서 답안을 보존하고 재개할 수 있도록 전달한다.
            throw exception;
        }
    }

    public enum GradingStatus {
        CORRECT,
        INCORRECT,
        UNGRADABLE
    }

    // 최종 판정과 채점 근거, 답안에서 일치한 핵심어를 함께 반환한다.
    public record Grade(GradingStatus status, String reason, List<String> matchedKeywords) {
    }
}