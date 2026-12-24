package com.parentingbystudy.backend.activity.quiz.service;

import com.parentingbystudy.backend.activity.core.entity.ActionSlot;
import com.parentingbystudy.backend.activity.core.entity.ActivityType;
import com.parentingbystudy.backend.activity.core.repository.ActionSlotRepository;
import com.parentingbystudy.backend.activity.quiz.dto.response.QuizStartResponse;
import com.parentingbystudy.backend.activity.quiz.dto.response.QuizStartResponse.Choice;
import com.parentingbystudy.backend.activity.quiz.dto.response.QuizStartResponse.Question;
import com.parentingbystudy.backend.activity.quiz.service.QuizQuestionIssueService.IssuedQuestion;
import com.parentingbystudy.backend.activity.quiz.service.QuizQuestionSelectionService.QuestionSelection;
import com.parentingbystudy.backend.activity.quiz.service.QuizStartValidationService.ValidatedQuizStart;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import com.parentingbystudy.backend.relationship.service.EmotionAssessmentService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

import java.util.List;

@Service
@RequiredArgsConstructor
public class QuizStartService {

    private static final int PERFECT_BONUS_STRESS_LIMIT = 140;

    private final QuizStartValidationService validationService;
    private final QuizQuestionSelectionService selectionService;
    private final QuizQuestionIssueService issueService;
    private final ActionSlotRepository actionSlotRepository;
    private final EmotionAssessmentService emotionAssessmentService;
    private final IdempotencyService idempotencyService;
    private final ResourceAccessService resourceAccessService;

    /**
     * 동일 요청 키의 재시도에는 최초 성공 응답을 반환한다.
     * 행동칸 시작, 문항 출제 및 성공 응답 저장을 함께 처리한다. (ACT-API-002)
     */
    @Transactional
    public IdempotencyResult<JsonNode> startQuiz(
            long memberId, long gameId, long slotId, String key) {

        String operation =
                "POST /v1/games/%d/activity-slots/%d/quiz-attempts"
                        .formatted(gameId, slotId);

        return idempotencyService.execute(
                memberId,
                key,
                true,
                operation,
                gameId,
                slotId,
                () -> resourceAccessService.requireGame(memberId, gameId),
                () -> new IdempotencyResult<>(
                        HttpStatus.CREATED.value(),
                        applyQuizStart(memberId, gameId, slotId)
                )
        );
    }

    private QuizStartResponse applyQuizStart(
            long memberId, long gameId, long slotId) {

        ValidatedQuizStart validated =
                validationService.validate(memberId, gameId, slotId);

        QuestionSelection selection =
                selectionService.selectQuestions(validated);

        ActionSlot slot = validated.slot();
        short initialStress = validated.daughter().stress();

        long emotionId = emotionAssessmentService
                .getOrInitializeCurrentAssessment(gameId)
                .assessmentId();

        // 실제 출제 소주제 및 시작 시점의 스트레스와 감정을 기록한다.
        slot.startQuiz(
                selection.subtopicId(),
                initialStress,
                emotionId
        );

        validated.monthPlan().startIfPlanning();

        // DB에서 출제 문항과 행동칸의 소주제 일치를 검증하므로
        // 행동칸의 변경 내용을 먼저 반영한다.
        actionSlotRepository.saveAndFlush(slot);

        IssuedQuestion firstQuestion = issueService.issueQuestions(
                slot.getSlotId(),
                selection.questions()
        );

        return createResponse(
                slot,
                selection.questions().size(),
                initialStress,
                firstQuestion
        );
    }

    private QuizStartResponse createResponse(
            ActionSlot slot,
            int questionCount,
            short initialStress,
            IssuedQuestion firstQuestion) {

        ActivityType activityType = slot.getActivityType();
        String quizType = toQuizType(activityType);

        Integer timeLimitSec = activityType == ActivityType.TIMED_OX
                ? TimedOxGradingService.TIME_LIMIT_SECONDS
                : null;

        boolean perfectBonusEligible = isPerfectBonusEligible(activityType, initialStress);

        List<Choice> choices =
                activityType == ActivityType.MULTIPLE_CHOICE
                        ? firstQuestion.choices().stream()
                        .map(choice -> new Choice(
                                choice.getSlotOptionId().toString(),
                                choice.getOptionTextAtIssue()))
                        .toList()
                        : null;

        Question question = new Question(
                firstQuestion.question().getSlotQuestionId().toString(),
                quizType,
                firstQuestion.question().getPromptAtIssue(),
                choices
        );

        return new QuizStartResponse(
                slot.getSlotId().toString(),
                quizType,
                questionCount,
                timeLimitSec,
                perfectBonusEligible,
                question
        );
    }

    // DB에서 사용하는 활동 종류를 API 명세의 퀴즈 유형으로 변환한다.
    static String toQuizType(ActivityType activityType) {
        return switch (activityType) {
            case TIMED_OX -> "TRUE_FALSE";
            case MULTIPLE_CHOICE -> "MULTIPLE_CHOICE";
            case WRITTEN_ANSWER -> "SUBJECTIVE";
            default -> throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
        };
    }

    // 시작 스트레스와 퀴즈 유형으로 만점 보너스 자격을 판단한다. (ACT-API-002, ACT-API-011)
    static boolean isPerfectBonusEligible(ActivityType activityType, int initialStress) {
        return (activityType == ActivityType.TIMED_OX
                || activityType == ActivityType.MULTIPLE_CHOICE)
                && initialStress < PERFECT_BONUS_STRESS_LIMIT;
    }
}
