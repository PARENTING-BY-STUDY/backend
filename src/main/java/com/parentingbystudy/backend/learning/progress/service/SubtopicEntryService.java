package com.parentingbystudy.backend.learning.progress.service;

import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.learning.progress.dto.response.SubtopicEntryResponse;
import com.parentingbystudy.backend.learning.progress.repository.SubtopicEntryRepository;
import com.parentingbystudy.backend.learning.progress.repository.SubtopicEntryRepository.Target;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.schedule.entity.MonthPlan;
import com.parentingbystudy.backend.schedule.entity.MonthPlanState;
import com.parentingbystudy.backend.schedule.repository.MonthPlanRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
@RequiredArgsConstructor
public class SubtopicEntryService {

    private final SubtopicEntryRepository repository;
    private final EntryIdempotency idempotency;
    private final DaughterService daughterService;
    private final MonthPlanRepository monthPlans;

    // DOC-API-014에서 성공 응답 저장도 노트 공개와 같은 트랜잭션에 참여한다.
    // 중간에 취소되면 요청 키도 남지 않아 같은 키로 안전하게 다시 시도할 수 있다.
    @Transactional
    public SubtopicEntryResponse enter(long memberId, long gameId, long subtopicId, boolean resume, String key) {
        // 공통 서비스가 새 요청으로 판정한 경우에만 소유권을 확인하고 진도를 변경한다.
        return idempotency.execute(memberId, key, gameId, subtopicId, resume,
                () -> requireOwnership(memberId, gameId),
                () -> openChapter(memberId, gameId, subtopicId, resume));
    }

    // 월 전환에서만 호출한다. 일반 진입과 달리 바로 다음 장을 행동칸 소모 없이 공개한다. (SCH-API-002, DOC-API-014)
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean advanceAfterQuizLimit(long memberId, long progressId, long currentId, long nextId) {
        Target target = repository.lockTarget(memberId, nextId).orElse(null);
        if (target == null || target.progressId() != progressId || target.completed()
                || !target.prepared() || target.currentId() == null || target.currentId() != currentId
                || !repository.isImmediateSuccessor(currentId, nextId)) {
            return false;
        }

        // 공개 기록이 이미 있어도 최초 공개 시각과 보상을 보존하고 진도만 이동한다.
        repository.unlock(progressId, nextId);
        repository.selectSubtopic(progressId, nextId);
        return true;
    }

    // 완료된 과목도 마지막 진도와 이전 장의 공개·보상 이력을 유지한다. (SCH-API-002)
    @Transactional(propagation = Propagation.MANDATORY)
    public void completeLastSubtopic(long memberId, long progressId, long currentId) {
        Target target = repository.lockTarget(memberId, currentId).orElse(null);
        if (target != null && target.progressId() == progressId && target.prepared()
                && !target.completed() && target.currentId() != null && target.currentId() == currentId) {
            repository.completeIfLast(progressId, currentId);
        }
    }

    // 월간 대기를 잠근 일정 서비스에서만 사용한다. 직접 재개와 같은 공개 조건을 적용한다. (SCH-API-002)
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean resumeAutomatically(long memberId, long firstId) {
        Target target = repository.lockTarget(memberId, firstId).orElse(null);
        if (target == null || !target.prepared() || !isResumeCandidate(target, firstId)) {
            return false;
        }
        unlockAndSelect(target, firstId);
        return true;
    }

    private void requireOwnership(long memberId, long gameId) {
        if (!repository.ownsGame(memberId, gameId)) {
            throw new BusinessException(ErrorCode.GAME_ACCESS_DENIED);
        }
    }

    private SubtopicEntryResponse openChapter(long memberId, long gameId, long subtopicId, boolean resume) {
        // 휴식 완료와 같은 순서(딸, 월간 일정)로 먼저 잠근 뒤 진도를 잠가야 서로 기다리는 교착을 피할 수 있다.
        Optional<MonthPlan> waitingPlan = resume ? lockWaitingPlan(memberId, gameId) : Optional.empty();
        Target target = repository.lockTarget(memberId, subtopicId)
                .orElseThrow(() -> new BusinessException(ErrorCode.SUBTOPIC_NOT_FOUND));
        if (!target.prepared()) {
            throw new BusinessException(ErrorCode.DOCUMENT_PROCESSING);
        }

        String responseId = Long.toString(subtopicId);
        // 일반 요청으로 이후 소주제를 임의로 열 수 없게 한다. 다음 소주제 결정은 월 전환 처리에서 맡는다.
        if (resume) {
            // DOC-API-014. 다른 요청이 먼저 재개했다면 현재 선택과 공개 기록을 건드리지 않는다.
            if (waitingPlan.isEmpty()) {
                return new SubtopicEntryResponse(responseId, null, false, false);
            }
            if (!isResumeCandidate(target, subtopicId)) {
                throw new BusinessException(ErrorCode.SUBTOPIC_NOT_FOUND);
            }
            waitingPlan.get().resumeIfWaiting();
        } else if (!canOpenCurrent(target, subtopicId)) {
            // 지난 장을 다시 읽을 때는 현재 진도와 과목 완료 상태를 그대로 둔다.
            if (repository.isUnlocked(target.progressId(), subtopicId)) {
                return new SubtopicEntryResponse(responseId, responseId, false, false);
            }
            throw new BusinessException(ErrorCode.SUBTOPIC_NOT_FOUND);
        }

        // DOC-005에서 공개와 진도 변경은 하나의 작업이다. 어느 쪽이 실패해도 대기 해제까지 롤백한다.
        // 대기 중 일반 진입으로 이미 연 장에서 재개할 수도 있어 진도 갱신은 최초 공개 여부와 독립적으로 처리한다.
        boolean newlyAdded = unlockAndSelect(target, subtopicId);

        // ERD 28에는 별도 장 번호가 없다. 한 소주제에 한 장이므로 소주제 번호를 장 번호로 반환한다.
        return new SubtopicEntryResponse(responseId, responseId, newlyAdded, resume);
    }

    private boolean unlockAndSelect(Target target, long subtopicId) {
        boolean added = repository.unlock(target.progressId(), subtopicId);
        if (target.currentId() == null || target.currentId() != subtopicId) {
            repository.selectSubtopic(target.progressId(), subtopicId);
        }
        return added;
    }

    private Optional<MonthPlan> lockWaitingPlan(long memberId, long gameId) {
        var daughter = daughterService.getDaughterForUpdate(memberId, gameId);
        return repository.findMonthPlanId(gameId, daughter.year(), daughter.month())
                .flatMap(monthPlans::findByMonthPlanIdForUpdate)
                .filter(plan -> plan.getPlanState() == MonthPlanState.WAITING_FOR_SUBTOPIC);
    }

    // 재개 후보는 아직 학습하지 않은 과목의 첫 소주제다. (CHR-API-003)
    // 이미 끝까지 학습한 과목을 허용하면 새로 배울 내용 없이 대기만 풀린다.
    private boolean isResumeCandidate(Target target, long subtopicId) {
        return target.first() && canOpenCurrent(target, subtopicId) && !repository.hasStudied(target.progressId());
    }

    private boolean canOpenCurrent(Target target, long subtopicId) {
        if (target.completed()) {
            return false;
        }
        // 아직 진도가 지정되지 않은 과목은 정렬 순서상 첫 장에서만 시작한다.
        return target.currentId() == null ? target.first() : target.currentId() == subtopicId;
    }
}
