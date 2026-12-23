package com.parentingbystudy.backend.document.service;

import com.parentingbystudy.backend.document.entity.SourceProcessingAttempt;
import com.parentingbystudy.backend.document.repository.SourceProcessingAttemptRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

// 커리큘럼 시도의 성공·실패를 기록하고 다음 단계로 넘긴다. (DOC-API-013)
// 소주제 저장과 한 트랜잭션으로 묶는다.
@Service
@RequiredArgsConstructor
public class CurriculumAttemptService {

    private final SourceProcessingAttemptRepository attempts;
    private final DocumentAiFallbackService fallbackService;
    private final Clock clock;

    // 소주제를 저장할 자료 ID
    @Transactional(readOnly = true)
    public long findSourceId(long attemptId) {
        return find(attemptId).getSource().getSourceId();
    }

    // 성공 기록 → 콘텐츠 생성 예약
    @Transactional
    public void complete(long attemptId) {
        find(attemptId).complete(clock.instant());
        apply(attemptId);
    }

    // 실패 기록 → 재시도 또는 실패 확정
    @Transactional
    public void fail(long attemptId, String failureCode, String failureReason) {
        find(attemptId).fail(clock.instant(), failureCode, failureReason);
        apply(attemptId);
    }

    private SourceProcessingAttempt find(long attemptId) {
        return attempts.findById(attemptId)
                .orElseThrow(() -> new IllegalStateException("커리큘럼 처리 시도 없음: attemptId=" + attemptId));
    }

    private void apply(long attemptId) {
        // applyResult가 바뀐 상태를 읽도록 DB에 먼저 반영
        attempts.flush();
        // 반영 못 할 시 소주제 저장까지 되돌린다
        if (fallbackService.applyResult(attemptId).isEmpty()) {
            throw new IllegalStateException("커리큘럼 결과 미반영: attemptId=" + attemptId);
        }
    }
}
