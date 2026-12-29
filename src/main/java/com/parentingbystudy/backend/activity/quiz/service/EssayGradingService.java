package com.parentingbystudy.backend.activity.quiz.service;

import com.parentingbystudy.backend.activity.quiz.entity.Question;
import com.parentingbystudy.backend.activity.quiz.entity.SlotQuestion;
import com.parentingbystudy.backend.integration.ai.dto.EssayGradingRequest;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

@Service
public class EssayGradingService {

    private static final Set<String> MEANINGLESS_ANSWERS = Set.of("ㅋㅋㅋ", "ㅎㅎㅎ", "???");
    private static final Pattern SPACES = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);

    public enum Decision {
        CORRECT, INCORRECT, NEEDS_AI
    }

    public record Assessment(Decision decision, String reason, List<String> matchedKeywords) {
    }

    // 제출 원문은 보존하고 비교할 때만 공백과 끝 마침표 하나를 정리한다. (ACT-API-005)
    public Assessment assess(String answer, String modelAnswer, String[] keywords) {
        String input = normalizeSpaces(answer);
        if (input.isEmpty()) {
            return new Assessment(Decision.INCORRECT, "빈 답안", List.of());
        }
        if (MEANINGLESS_ANSWERS.contains(input)) {
            return new Assessment(Decision.INCORRECT, "무의미한 입력", List.of());
        }

        List<String> required = keywords == null ? List.of() : Arrays.stream(keywords)
                .filter(keyword -> keyword != null)
                .map(this::normalizeSpaces)
                .filter(keyword -> !keyword.isEmpty())
                .distinct()
                .toList();
        List<String> matched = required.stream().filter(input::contains).toList();

        // 핵심어가 모두 들어간 부정문이나 핵심어가 없는 동의어 답안은 의미 판정이 필요하다.
        if (!required.isEmpty() && matched.size() == required.size()
                && withoutFinalPeriod(input).equals(withoutFinalPeriod(normalizeSpaces(modelAnswer)))) {
            return new Assessment(Decision.CORRECT, "핵심어 전체 및 모범 답안 일치", matched);
        }
        return new Assessment(Decision.NEEDS_AI, null, matched);
    }

    private String normalizeSpaces(String text) {
        return SPACES.matcher(text).replaceAll(" ").strip();
    }

    private String withoutFinalPeriod(String text) {
        return text.endsWith(".") ? text.substring(0, text.length() - 1) : text;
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
