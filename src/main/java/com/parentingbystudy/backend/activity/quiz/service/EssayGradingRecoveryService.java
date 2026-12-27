package com.parentingbystudy.backend.activity.quiz.service;

import com.parentingbystudy.backend.activity.quiz.service.EssayAnswerService.Grade;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class EssayGradingRecoveryService {

    private final EssayAnswerValidationService validationService;
    private final IdempotencyRepository idempotencyRepository;
    private final ObjectMapper objectMapper;

    // 결과 저장에 실패했을 때 최초 제출 정보와 일치하는 저장 판정만 복원한다.
    // AI를 다시 호출하거나 이 단계에서 성장 보상을 지급하지 않는다. (ACT-API-005)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Optional<Grade> findPreservedGrade(
            long memberId, long gameId, long attemptId, long questionId,
            UUID requestId, String answer) {

        if (!idempotencyRepository.tryLock(memberId, requestId)) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
        }

        var target = validationService.lockGradingQuestion(
                memberId, gameId, attemptId, questionId, requestId, answer);

        var metadata = objectMapper.readTree(target.question().getGradingBasis());
        var saved = metadata.path("pendingEssayGrade");

        // 진행 중인 AI 호출의 결과가 아직 도착하지 않았을 수 있다.
        if (saved.isMissingNode()) {
            return Optional.empty();
        }

        if (!saved.isObject()) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }

        var grade = objectMapper.treeToValue(saved, Grade.class);
        if (grade.status() == null || grade.matchedKeywords() == null) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }

        return Optional.of(grade);
    }

    // 이전 채점 프로세스가 종료됐음을 운영 측에서 확인한 경우에만 호출한다.
    // 사용자 제출 경로에서는 진행 중인 요청을 강제로 재시도 상태로 바꾸지 않는다.
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recoverInterruptedGrading(
            long memberId, long gameId, long attemptId, long questionId,
            UUID requestId, String answer) {

        if (!idempotencyRepository.tryLock(memberId, requestId)) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
        }

        var target = validationService.lockGradingQuestion(
                memberId, gameId, attemptId, questionId, requestId, answer);

        var item = target.question();
        var metadata = objectMapper.readTree(item.getGradingBasis());

        // 판정이 보존된 경우에는 채점 결과 저장만 재개해야 한다.
        if (metadata.has("pendingEssayGrade")) {
            throw new BusinessException(ErrorCode.ANSWER_ALREADY_SUBMITTED);
        }

        item.markEssayRetryPending();
    }
}