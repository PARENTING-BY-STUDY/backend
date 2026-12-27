package com.parentingbystudy.backend.activity.quiz.service;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.integration.ai.client.EssayGradingClient;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class EssayAnswerService {

    private final EssayGradingClient gradingClient;

    // 제출 접수 트랜잭션이 끝난 뒤 준비된 요청으로 AI를 호출한다. (ACT-API-005)
    public Grade gradeAnswer(EssayAnswerPreparationService.PreparedAnswer prepared) {
        var gradingRequest = prepared.gradingRequest();
        List<String> matchedKeywords = prepared.matchedKeywords();

        // 빈 답안과 공백만 있는 답안은 접수 단계에서 AI 요청을 생략한다.
        if (gradingRequest == null) {
            return new Grade(GradingStatus.INCORRECT, "빈 답안", List.of());
        }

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