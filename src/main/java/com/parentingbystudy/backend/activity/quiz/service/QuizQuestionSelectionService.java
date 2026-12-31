package com.parentingbystudy.backend.activity.quiz.service;

import com.parentingbystudy.backend.activity.core.entity.ActivityType;
import com.parentingbystudy.backend.activity.quiz.entity.Question;
import com.parentingbystudy.backend.activity.quiz.entity.SlotQuestion;
import com.parentingbystudy.backend.activity.quiz.repository.QuestionRepository;
import com.parentingbystudy.backend.activity.quiz.repository.SlotQuestionRepository;
import com.parentingbystudy.backend.activity.quiz.service.QuizStartValidationService.ValidatedQuizStart;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.learning.progress.repository.SubtopicEntryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class QuizQuestionSelectionService {

    static final int OBJECTIVE_QUESTION_COUNT = 3;
    private static final int SUBJECTIVE_QUESTION_COUNT = 1;

    private final QuestionRepository questionRepository;
    private final SlotQuestionRepository slotQuestionRepository;
    private final SubtopicEntryRepository subtopicEntryRepository;

    @Transactional(propagation = Propagation.MANDATORY)
    public QuestionSelection selectQuestions(ValidatedQuizStart validated) {
        ActivityType activityType = validated.slot().getActivityType();
        Long progressId = validated.slot().getProgressId();
        Long subtopicId = validated.subject().currentSubtopicId();

        int requiredCount = activityType == ActivityType.WRITTEN_ANSWER
                ? SUBJECTIVE_QUESTION_COUNT
                : OBJECTIVE_QUESTION_COUNT;

        List<Question> candidates = questionRepository
                .findVerifiedQuestions(subtopicId, activityType.name());

        long baseQuestionCount = candidates.stream()
                .filter(question -> question.getBaseQuestionId() == null)
                .count();

        boolean fallback = baseQuestionCount < requiredCount;

        // 현재 소주제의 기본 문항이 부족하면 해당 칸만 이전 소주제로 진행한다.
        if (fallback) {
            subtopicId = validated.subject().previousSubtopicId();

            if (subtopicId == null
                    || !subtopicEntryRepository.isUnlocked(progressId, subtopicId)) {
                throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
            }

            candidates = questionRepository
                    .findVerifiedQuestions(subtopicId, activityType.name());
        }

        Map<Long, SlotQuestion> latestHistory =
                findLatestHistory(progressId, subtopicId);

        List<Question> selected = prioritizeQuestions(
                candidates, latestHistory, requiredCount, fallback);

        if (selected.size() != requiredCount) {
            throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
        }

        List<SelectedQuestion> questions = selected.stream()
                .map(question -> new SelectedQuestion(
                        question,
                        latestHistory.get(question.getQuestionId())))
                .toList();

        return new QuestionSelection(subtopicId, questions);
    }

    private Map<Long, SlotQuestion> findLatestHistory(
            Long progressId, Long subtopicId) {

        Map<Long, SlotQuestion> latestHistory = new HashMap<>();

        for (SlotQuestion history : slotQuestionRepository
                .findQuestionHistory(progressId, subtopicId)) {

            if (history.getOriginalQuestionId() != null) {
                latestHistory.putIfAbsent(
                        history.getOriginalQuestionId(), history);
            }
        }

        return latestHistory;
    }

    private List<Question> prioritizeQuestions(
            List<Question> candidates,
            Map<Long, SlotQuestion> latestHistory,
            int requiredCount,
            boolean fallback) {

        Map<Long, Question> prioritized = new LinkedHashMap<>();

        // 1. 미출제 기본 문항
        candidates.stream()
                .filter(question -> question.getBaseQuestionId() == null)
                .filter(question -> !latestHistory.containsKey(
                        question.getQuestionId()))
                .forEach(question -> prioritized.put(
                        question.getQuestionId(), question));

        // 2. 가장 최근 풀이 결과가 오답인 문항
        candidates.stream()
                .filter(question -> isIncorrect(
                        latestHistory.get(question.getQuestionId())))
                .forEach(question -> prioritized.putIfAbsent(
                        question.getQuestionId(), question));

        // 3. 오래전에 정답을 맞힌 문항의 미출제 심화 문항
        candidates.stream()
                .filter(question -> question.getBaseQuestionId() != null)
                .filter(question -> !latestHistory.containsKey(
                        question.getQuestionId()))
                .filter(question -> isCorrect(
                        latestHistory.get(question.getBaseQuestionId())))
                .sorted(Comparator.comparing((Question question) ->
                                latestHistory.get(question.getBaseQuestionId())
                                        .getAnsweredAt())
                        .thenComparing(Question::getQuestionId))
                .forEach(question -> prioritized.putIfAbsent(
                        question.getQuestionId(), question));

        // 4. 현재 소주제의 부족분은 오래전에 맞힌 문항부터 채운다.
        if (!fallback && prioritized.size() < requiredCount) {
            candidates.stream()
                    .filter(question -> isCorrect(
                            latestHistory.get(question.getQuestionId())))
                    .sorted(Comparator.comparing((Question question) ->
                                    latestHistory.get(question.getQuestionId()).getAnsweredAt())
                            .thenComparing(Question::getQuestionId))
                    .forEach(question -> prioritized.putIfAbsent(
                            question.getQuestionId(), question));
        }

        // 5. 이전 소주제 복습 시 부족한 수량을 같은 유형의 검증 문항으로 채운다.
        if (fallback) {
            candidates.forEach(question -> prioritized.putIfAbsent(
                    question.getQuestionId(), question));
        }

        return prioritized.values().stream()
                .limit(requiredCount)
                .toList();
    }

    private boolean isCorrect(SlotQuestion history) {
        return history != null && Boolean.TRUE.equals(history.getCorrect());
    }

    private boolean isIncorrect(SlotQuestion history) {
        return history != null && Boolean.FALSE.equals(history.getCorrect());
    }

    public record SelectedQuestion(
            Question question,
            SlotQuestion previousIssue
    ) {
    }

    public record QuestionSelection(
            Long subtopicId,
            List<SelectedQuestion> questions
    ) {
    }
}
