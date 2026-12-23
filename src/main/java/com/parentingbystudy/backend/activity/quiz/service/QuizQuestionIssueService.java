package com.parentingbystudy.backend.activity.quiz.service;

import com.parentingbystudy.backend.activity.core.entity.ActivityType;
import com.parentingbystudy.backend.activity.quiz.entity.Question;
import com.parentingbystudy.backend.activity.quiz.entity.QuestionOption;
import com.parentingbystudy.backend.activity.quiz.entity.SlotOption;
import com.parentingbystudy.backend.activity.quiz.entity.SlotQuestion;
import com.parentingbystudy.backend.activity.quiz.repository.QuestionOptionRepository;
import com.parentingbystudy.backend.activity.quiz.repository.SlotOptionRepository;
import com.parentingbystudy.backend.activity.quiz.repository.SlotQuestionRepository;
import com.parentingbystudy.backend.activity.quiz.service.QuizQuestionSelectionService.SelectedQuestion;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class QuizQuestionIssueService {

    private static final int CHOICE_COUNT = 4;

    private final SlotQuestionRepository slotQuestionRepository;
    private final SlotOptionRepository slotOptionRepository;
    private final QuestionOptionRepository questionOptionRepository;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    // 예정된 전체 문항과 보기를 저장하고 첫 문항만 개시한다. (ACT-API-002)
    @Transactional(propagation = Propagation.MANDATORY)
    public IssuedQuestion issueQuestions(
            Long slotId, List<SelectedQuestion> selectedQuestions) {

        List<IssuedQuestion> issuedQuestions = new ArrayList<>();
        short questionNo = 1;

        for (SelectedQuestion selected : selectedQuestions) {
            Question question = selected.question();

            SlotQuestion issued = slotQuestionRepository.save(
                    new SlotQuestion(
                            slotId,
                            question.getQuestionId(),
                            questionNo++,
                            question.getPrompt(),
                            createGradingSnapshot(question)
                    ));

            List<SlotOption> choices =
                    question.getQuestionKind() == ActivityType.MULTIPLE_CHOICE
                            ? saveChoices(issued, selected)
                            : List.of();

            issuedQuestions.add(new IssuedQuestion(issued, choices));
        }

        IssuedQuestion firstQuestion = issuedQuestions.getFirst();
        firstQuestion.question().open(clock.instant());

        return firstQuestion;
    }

    // 출제 당시 정답과 채점에 필요한 정보를 보존한다.
    private String createGradingSnapshot(Question question) {
        Map<String, Object> snapshot = switch (question.getQuestionKind()) {
            case TIMED_OX -> Map.of(
                    "truthAnswer", question.getTruthAnswer()
            );
            case WRITTEN_ANSWER -> Map.of(
                    "subjectiveKind", question.getSubjectiveKind(),
                    "modelAnswer", question.getModelAnswer(),
                    "gradingCriteria", question.getGradingCriteria(),
                    "keywords", question.getKeywords()
            );
            default -> Map.of();
        };

        return snapshot.isEmpty()
                ? null
                : objectMapper.writeValueAsString(
                Map.of("gradingSnapshot", snapshot));
    }

    private List<SlotOption> saveChoices(
            SlotQuestion issued, SelectedQuestion selected) {

        List<QuestionOption> options = new ArrayList<>(
                questionOptionRepository.findByQuestionIdOrderByOptionNoAsc(
                        selected.question().getQuestionId()));

        if (options.size() != CHOICE_COUNT
                || options.stream().filter(QuestionOption::isCorrect).count() != 1
                || options.stream().map(QuestionOption::getOptionText)
                .distinct().count() != CHOICE_COUNT) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }

        SlotQuestion previousIssue = selected.previousIssue();

        // 오답 문항의 재출제 시에만 보기 순서를 섞는다.
        if (previousIssue != null
                && Boolean.FALSE.equals(previousIssue.getCorrect())) {
            shuffleChoices(options, previousIssue.getSlotQuestionId());
        }

        List<SlotOption> issuedChoices = new ArrayList<>();
        short displayNo = 1;

        for (QuestionOption option : options) {
            issuedChoices.add(new SlotOption(
                    issued.getSlotQuestionId(),
                    displayNo++,
                    option.getOptionText(),
                    option.isCorrect()
            ));
        }

        return slotOptionRepository.saveAll(issuedChoices);
    }

    // 직전 출제와 동일한 보기 순서가 나오면 다시 섞는다. (ACT-API-004)
    private void shuffleChoices(
            List<QuestionOption> options, Long previousQuestionId) {

        List<String> previousOrder = slotOptionRepository
                .findBySlotQuestionIdOrderByDisplayNoAsc(previousQuestionId)
                .stream()
                .map(SlotOption::getOptionTextAtIssue)
                .toList();

        if (previousOrder.size() != CHOICE_COUNT) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }

        do {
            Collections.shuffle(options);
        } while (options.stream()
                .map(QuestionOption::getOptionText)
                .toList()
                .equals(previousOrder));
    }

    public record IssuedQuestion(
            SlotQuestion question,
            List<SlotOption> choices
    ) {
    }
}
