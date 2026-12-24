package com.parentingbystudy.backend.activity.quiz.service;

import com.parentingbystudy.backend.activity.quiz.entity.SlotQuestion;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;

@Service
@RequiredArgsConstructor
public class TimedOxGradingService {

    static final int TIME_LIMIT_SECONDS = 8;
    private static final int CORRECT_STRESS_DELTA = -5;
    private static final int INCORRECT_STRESS_DELTA = 20;

    private final ObjectMapper objectMapper;

    // 서버 최초 공개 시각부터 답안 도착까지 8초를 초과하면 오답 처리한다. (ACT-003, ACT-API-003)
    public Grade grade(SlotQuestion question, boolean answer, Instant receivedAt) {
        Instant openedAt = question.getOpenedAt();
        if (openedAt == null || receivedAt.isBefore(openedAt)) {
            throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
        }

        if (isExpired(openedAt, receivedAt)) {
            return timeoutGrade();
        }

        boolean correct = answer == readTruthAnswer(question);
        int requestedStressDelta = correct ? CORRECT_STRESS_DELTA : INCORRECT_STRESS_DELTA;
        return new Grade(false, correct, requestedStressDelta);
    }

    // 제출과 진행 조회에서 같은 8초 경계를 적용한다. (ACT-API-003, ACT-API-011)
    boolean isExpired(Instant openedAt, Instant checkedAt) {
        return openedAt != null
                && checkedAt.isAfter(openedAt.plusSeconds(TIME_LIMIT_SECONDS));
    }

    Grade timeoutGrade() {
        return new Grade(true, false, INCORRECT_STRESS_DELTA);
    }

    // 출제 당시 보존한 정답으로 채점한다. (ACT-API-002, ACT-API-003)
    private boolean readTruthAnswer(SlotQuestion question) {
        String gradingBasis = question.getGradingBasis();
        if (gradingBasis == null || gradingBasis.isBlank()) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }

        JsonNode truthAnswer = objectMapper.readTree(gradingBasis)
                .path("gradingSnapshot")
                .path("truthAnswer");
        if (!truthAnswer.isBoolean()) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }

        return truthAnswer.booleanValue();
    }

    public record Grade(boolean timedOut, boolean correct, int requestedStressDelta) {
    }
}