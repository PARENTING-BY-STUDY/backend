package com.parentingbystudy.backend.activity.quiz.service;

import com.parentingbystudy.backend.activity.quiz.entity.Question;
import com.parentingbystudy.backend.activity.quiz.entity.SlotQuestion;
import com.parentingbystudy.backend.integration.ai.dto.EssayGradingRequest;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.List;

@Service
public class EssayGradingService {

    // 빈 문자열은 AI 채점 없이 오답으로 확정한다. (ACT-API-005)
    // 팀 협의 전까지 공백만 입력한 답안도 같은 기준을 적용한다.
    public boolean isBlankAnswer(String answer) {
        return answer.isBlank();
    }

    // 핵심어가 모두 포함돼도 문장의 의미가 반대일 수 있다.
    // 팀 협의 전까지 공백이 아닌 답안은 핵심어 대조 후 AI에 최종 판정을 맡긴다. (AI-API-007)
    public boolean requiresAiGrading(String answer) {
        return !isBlankAnswer(answer);
    }

    // 문항에 등록된 핵심어 중 답안에 그대로 포함된 항목을 찾는다.
    // 핵심어 대조 결과는 이후 정오 판정과 채점 근거 작성에 사용한다. (ACT-API-005)
    public List<String> findMatchedKeywords(String answer, String[] keywords) {
        if (keywords == null || keywords.length == 0) {
            return List.of();
        }

        return Arrays.stream(keywords)
                .filter(keyword -> keyword != null && !keyword.isBlank())
                .filter(answer::contains)
                .distinct()
                .toList();
    }

    // 출제 당시 본문과 저장된 채점 기준으로 AI 요청을 만든다. (AI-API-007)
    public EssayGradingRequest createGradingRequest(
            SlotQuestion slotQuestion, Question question, String answer,
            String modelAnswer, String[] keywords, String gradingCriteria) {

        // 출제 문항과 원본 문항이 올바르게 연결됐는지 확인한다.
        if (slotQuestion.getOriginalQuestionId() == null
                || !slotQuestion.getOriginalQuestionId().equals(question.getQuestionId())) {
            throw new IllegalArgumentException("출제 문항과 원본 문항이 일치하지 않습니다.");
        }

        // 답안에 없는 핵심어도 AI가 검토할 수 있도록 출제 당시 목록 전체를 전달한다.
        List<String> allKeywords = keywords == null
                ? List.of()
                : Arrays.stream(keywords)
                .filter(keyword -> keyword != null && !keyword.isBlank())
                .toList();

        return new EssayGradingRequest(
                slotQuestion.getSlotQuestionId().toString(),
                slotQuestion.getPromptAtIssue(),
                answer,
                modelAnswer,
                allKeywords,
                gradingCriteria
        );
    }
}