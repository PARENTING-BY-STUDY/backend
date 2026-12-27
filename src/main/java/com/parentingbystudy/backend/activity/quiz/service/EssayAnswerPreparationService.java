package com.parentingbystudy.backend.activity.quiz.service;

import com.parentingbystudy.backend.activity.quiz.dto.request.EssayAnswerRequest;
import com.parentingbystudy.backend.activity.quiz.entity.SlotQuestion;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.global.idempotency.IdempotencyRepository;
import com.parentingbystudy.backend.integration.ai.dto.EssayGradingRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class EssayAnswerPreparationService {

    private final EssayAnswerValidationService validationService;
    private final EssayGradingService gradingService;
    private final IdempotencyRepository idempotencyRepository;
    private final ObjectMapper objectMapper;

    // 문항 잠금 안에서 제출을 접수하고, AI 호출에 필요한 값만 반환한다. (ACT-API-005)
    // 호출하는 서비스는 트랜잭션 없이 이 메서드를 호출해야 한다.
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public PreparedAnswer prepare(
            long memberId, long gameId, long attemptId, long questionId,
            String key, EssayAnswerRequest request) {

        UUID requestId = IdempotencyKey.parse(key, true);
        String answer = request.answer();

        // 같은 회원의 동일 요청 키가 다른 트랜잭션에서 처리 중이면 즉시 거절한다.
        if (!idempotencyRepository.tryLock(memberId, requestId)) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
        }

        // 딸, 월간 일정, 행동칸, 출제 문항 순서로 잠그고 최초 제출 여부를 확인한다.
        var validated = validationService.validate(
                memberId, gameId, attemptId, questionId, requestId, answer);
        SlotQuestion slotQuestion = validated.slotQuestion();

        // 두 요청이 동시에 들어와도 먼저 잠금을 얻은 요청만 채점을 시작할 수 있다.
        if ("RETRY_PENDING".equals(slotQuestion.getAnswerState())) {
            slotQuestion.startEssayGradingRetry();
        } else {
            slotQuestion.recordFirstEssaySubmission(requestId, answer, objectMapper);
        }

        // 빈 답안도 최초 제출 기록을 남기고 AI 호출 없이 오답으로 처리한다.
        if (!gradingService.requiresAiGrading(answer)) {
            return new PreparedAnswer(requestId, null, List.of());
        }

        // 최초 채점과 재채점 모두 출제 당시 저장한 기준을 사용한다. (AI-API-007)
        var snapshot = objectMapper.readTree(slotQuestion.getGradingBasis())
                .path("gradingSnapshot");

        if (!snapshot.isObject()
                || !snapshot.path("modelAnswer").isString()
                || !snapshot.path("gradingCriteria").isString()
                || !snapshot.path("keywords").isArray()) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }

        String[] keywords = objectMapper.treeToValue(snapshot.path("keywords"), String[].class);
        List<String> matchedKeywords = gradingService.findMatchedKeywords(answer, keywords);

        // 핵심어가 모두 일치해도 팀 협의 전까지 AI에 최종 판정을 맡긴다.
        EssayGradingRequest gradingRequest = gradingService.createGradingRequest(
                slotQuestion,
                validated.question(),
                answer,
                snapshot.path("modelAnswer").asString(),
                keywords,
                snapshot.path("gradingCriteria").asString()
        );

        return new PreparedAnswer(requestId, gradingRequest, matchedKeywords);
    }

    // AI 장애를 사용자에게 전달하기 전에 재시도 대기 상태를 별도로 커밋한다. (ACT-API-005)
    // 최초 요청 키와 답안은 보존하고 행동칸과 스탯은 변경하지 않는다.
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markRetryPending(
            long memberId, long gameId, long attemptId, long questionId,
            UUID requestId, String answer) {

        // 장애 복구 시 문항만 재시도 대기로 전환하고 행동칸은 진행 중으로 둔다.
        var target = validationService.lockGradingQuestion(
                memberId, gameId, attemptId, questionId, requestId, answer);

        target.question().markEssayRetryPending();
    }

    // 트랜잭션 종료 후에도 출제 문항 엔티티를 다시 조회하지 않고 채점할 수 있다.
    // 빈 답안이면 gradingRequest가 null이다.
    public record PreparedAnswer(
            UUID requestId,
            EssayGradingRequest gradingRequest,
            List<String> matchedKeywords
    ) {
    }
}