package com.parentingbystudy.backend.activity.quiz.service;

import com.parentingbystudy.backend.activity.core.entity.ActivityType;
import com.parentingbystudy.backend.activity.quiz.dto.request.MultipleChoiceAnswerRequest;
import com.parentingbystudy.backend.activity.quiz.dto.response.MultipleChoiceAnswerResponse;
import com.parentingbystudy.backend.activity.quiz.dto.response.MultipleChoiceAnswerResponse.Choice;
import com.parentingbystudy.backend.activity.quiz.dto.response.MultipleChoiceAnswerResponse.NextQuestion;
import com.parentingbystudy.backend.activity.quiz.dto.response.MultipleChoiceAnswerResponse.Stats;
import com.parentingbystudy.backend.activity.quiz.repository.MultipleChoiceAnswerRepository;
import com.parentingbystudy.backend.activity.quiz.repository.MultipleChoiceAnswerRepository.IssuedQuestion;
import com.parentingbystudy.backend.activity.quiz.service.MultipleChoiceAnswerValidationService.ValidatedAnswer;
import com.parentingbystudy.backend.daughter.core.entity.Daughter;
import com.parentingbystudy.backend.relationship.service.RunawayJudgeService;
import com.parentingbystudy.backend.relationship.service.RunawayJudgeService.Outcome;
import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.daughter.core.service.DaughterService.DaughterStats;
import com.parentingbystudy.backend.daughter.core.service.DaughterService.StatChangeResult;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.ErrorResponse.FieldError;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

@Service
@RequiredArgsConstructor
public class MultipleChoiceAnswerService {

    private static final int CORRECT_STRESS_DELTA = -10;
    private static final int INCORRECT_STRESS_DELTA = 20;
    private static final int CHOICE_COUNT = 4;

    private final MultipleChoiceAnswerValidationService validationService;
    private final MultipleChoiceAnswerRepository answerRepository;
    private final DaughterService daughterService;
    private final IdempotencyService idempotencyService;
    private final ResourceAccessService resourceAccessService;
    private final Clock clock;
    private final QuizFinishService quizFinishService;
    private final RunawayJudgeService runawayJudgeService;

    /**
     * 답안 처리와 스탯 변경 및 멱등성 응답 저장을 동일 트랜잭션에서 수행한다.
     * 동일 요청 키와 동일 답안의 재시도에는 최초 성공 응답을 반환한다. (ACT-API-004)
     */
    @Transactional
    public IdempotencyResult<JsonNode> submitAnswer(
            long memberId, long gameId, long attemptId,
            long questionId, String key,
            MultipleChoiceAnswerRequest request) {

        long choiceId = parseChoiceId(request.choiceId());

        String operation =
                "POST /v1/games/%d/quiz-attempts/%d/questions/%d/answers"
                        .formatted(gameId, attemptId, questionId);

        return idempotencyService.execute(
                memberId,
                key,
                true,
                operation,
                gameId,
                choiceId,
                () -> resourceAccessService.requireGame(memberId, gameId),
                () -> new IdempotencyResult<>(
                        HttpStatus.OK.value(),
                        applyAnswer(
                                memberId, gameId, attemptId,
                                questionId, choiceId)
                )
        );
    }

    private MultipleChoiceAnswerResponse applyAnswer(
            long memberId, long gameId, long attemptId,
            long questionId, long choiceId) {

        ValidatedAnswer answer = validationService.validate(
                memberId, gameId, attemptId, questionId, choiceId);

        int requestedStressDelta = answer.correct()
                ? CORRECT_STRESS_DELTA
                : INCORRECT_STRESS_DELTA;

        // 정답은 스트레스 -10, 오답은 +20을 적용하고 실제 변화량을 확인한다. (ACT-API-004)
        StatChangeResult result = daughterService.changeStats(
                memberId, gameId, 0, requestedStressDelta);

        Instant now = clock.instant();

        // 이미 답한 문항을 다시 처리하지 않도록 답안과 실제 스트레스 변화량을 저장한다. (ACT-API-004)
        int updatedRows = answerRepository.saveAnswer(
                attemptId,
                answer.questionId(),
                answer.choiceId(),
                answer.correct(),
                result.stressDelta(),
                now
        );

        if (updatedRows != 1) {
            throw new BusinessException(
                    ErrorCode.ANSWER_ALREADY_SUBMITTED);
        }

        // 답안을 저장한 뒤 마지막 문항과 중간 가출을 구분한다. (ACT-API-004, ACT-API-007)
        boolean completed = answer.nextQuestion() == null;
        NextQuestion nextQuestion = null;

        if (completed) {
            quizFinishService.finishObjective(memberId, gameId, attemptId, now);
        } else if (result.stress() == Daughter.MAX_STRESS) {
            // 중간 가출 시 다음 문항을 공개하거나 부분 보상을 지급하지 않는다. (REL-API-004)
            var daughter = daughterService.getDaughterForUpdate(memberId, gameId);
            var judgment = runawayJudgeService.judgeAfterStressChange(
                    gameId, daughter.year(), daughter.month(), attemptId);

            if (judgment.outcome() != Outcome.RUNAWAY) {
                // 기존 O/X와 동일하게 엔딩 우선 처리 연동 전에는 미확정 상태를 남기지 않는다.
                throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
            }
        } else {
            nextQuestion = openNextQuestion(attemptId, answer.nextQuestion(), now);
        }

        DaughterStats daughterStats =
                daughterService.getStatsForUpdate(memberId, gameId);

        Stats stats = new Stats(
                daughterStats.affection(),
                daughterStats.knowledge(),
                daughterStats.logic(),
                daughterStats.agility(),
                daughterStats.sensitivity(),
                daughterStats.stress()
        );

        // 스트레스 방어권은 고도화 범위이므로 현재 MVP에서는 미사용 상태를 반환한다. (ACT-API-004, ACT-012)
        return new MultipleChoiceAnswerResponse(
                Long.toString(answer.questionId()),
                answer.correct(),
                result.stressDelta(),
                false,
                stats,
                completed,
                nextQuestion
        );
    }

    private NextQuestion openNextQuestion(
            long attemptId, IssuedQuestion question, Instant openedAt) {

        List<Choice> choices = answerRepository
                .findChoices(question.questionId())
                .stream()
                .map(choice -> new Choice(
                        Long.toString(choice.choiceId()),
                        choice.text()))
                .toList();

        // 출제된 4지선다 문항에는 보기 4개가 존재해야 한다. (ACT-API-002)
        if (choices.size() != CHOICE_COUNT) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }

        int updatedRows = answerRepository.openQuestion(
                attemptId, question.questionId(), openedAt);

        if (updatedRows != 1) {
            throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
        }

        return new NextQuestion(
                Long.toString(question.questionId()),
                ActivityType.MULTIPLE_CHOICE.name(),
                question.prompt(),
                choices
        );
    }

    // API의 문자열 보기 ID를 DB 식별자인 BIGINT로 변환한다. (ACT-API-004)
    private long parseChoiceId(String choiceId) {
        try {
            long id = Long.parseLong(choiceId);

            if (id > 0) {
                return id;
            }
        } catch (NumberFormatException exception) {
            // 변환할 수 없는 값은 공통 답안 입력 오류로 처리한다.
        }

        throw new BusinessException(
                ErrorCode.ANSWER_INVALID,
                List.of(new FieldError(
                        "choiceId",
                        "올바른 보기 ID를 입력해 주세요."))
        );
    }
}