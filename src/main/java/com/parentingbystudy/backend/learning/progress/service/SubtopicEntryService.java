package com.parentingbystudy.backend.learning.progress.service;

import com.parentingbystudy.backend.learning.progress.dto.response.SubtopicEntryResponse;
import com.parentingbystudy.backend.learning.progress.repository.SubtopicEntryRepository;
import com.parentingbystudy.backend.learning.progress.repository.SubtopicEntryRepository.Target;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
@RequiredArgsConstructor
public class SubtopicEntryService {

    private final SubtopicEntryRepository repository;
    private final EntryIdempotency idempotency;
    private final Optional<MonthlyStudyResume> monthlyResume;

    // DOC-API-014에서 성공 응답 저장도 노트 공개와 같은 트랜잭션에 참여한다.
    // 중간에 취소되면 요청 키도 남지 않아 같은 키로 안전하게 다시 시도할 수 있다.
    @Transactional
    public SubtopicEntryResponse enter(long memberId, long gameId, long subtopicId, boolean resume, String key) {
        // 공통 서비스가 새 요청으로 판정한 경우에만 소유권을 확인하고 진도를 변경한다.
        return idempotency.execute(memberId, key, gameId, subtopicId, resume,
                () -> requireOwnership(memberId, gameId),
                () -> openChapter(memberId, gameId, subtopicId, resume));
    }

    private void requireOwnership(long memberId, long gameId) {
        if (!repository.ownsGame(memberId, gameId)) {
            throw new BusinessException(ErrorCode.GAME_ACCESS_DENIED);
        }
    }

    private SubtopicEntryResponse openChapter(long memberId, long gameId, long subtopicId, boolean resume) {
        Target target = repository.lockTarget(memberId, subtopicId)
                .orElseThrow(() -> new BusinessException(ErrorCode.SUBTOPIC_NOT_FOUND));
        if (!target.prepared()) {
            throw new BusinessException(ErrorCode.DOCUMENT_PROCESSING);
        }

        String responseId = Long.toString(subtopicId);
        // 일반 요청으로 이후 소주제를 임의로 열 수 없게 한다. 다음 소주제 결정은 월 전환 처리에서 맡는다.
        // 직접 재개는 기존 진도와 다른 후보도 가능하므로 월간 서비스에서 별도로 검증한다.
        if (resume) {
            // 월간 서비스가 없는 환경에서 재개 성공을 반환하면 실제 일정은 대기 상태로 남는다.
            // 이 경우 일반 진입으로 대체하지 않고, 진도를 쓰기 전에 요청을 중단한다.
            boolean resumed = monthlyResume.orElseThrow(() -> new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR))
                    .resume(gameId, target.progressId(), subtopicId);
            // DOC-API-014. 다른 요청이 먼저 재개했다면 현재 선택과 공개 기록을 건드리지 않는다.
            if (!resumed) {
                return new SubtopicEntryResponse(responseId, null, false, false);
            }
        } else if (!canOpenCurrent(target, subtopicId)) {
            // 지난 장을 다시 읽을 때는 현재 진도와 과목 완료 상태를 그대로 둔다.
            if (repository.isUnlocked(target.progressId(), subtopicId)) {
                return new SubtopicEntryResponse(responseId, responseId, false, false);
            }
            throw new BusinessException(ErrorCode.SUBTOPIC_NOT_FOUND);
        }

        // DOC-005에서 공개와 진도 변경은 하나의 작업이다. 어느 쪽이 실패해도 대기 해제까지 롤백한다.
        // 이미 열린 장으로 직접 재개할 수도 있어 진도 갱신은 최초 공개 여부와 독립적으로 처리한다.
        boolean newlyAdded = repository.unlock(target.progressId(), subtopicId);
        if (target.currentId() == null || target.currentId() != subtopicId) {
            repository.selectSubtopic(target.progressId(), subtopicId);
        }

        // ERD 28에는 별도 장 번호가 없다. 한 소주제에 한 장이므로 소주제 번호를 장 번호로 반환한다.
        return new SubtopicEntryResponse(responseId, responseId, newlyAdded, resume);
    }

    private boolean canOpenCurrent(Target target, long subtopicId) {
        if (target.completed()) {
            return false;
        }
        // 아직 진도가 지정되지 않은 과목은 정렬 순서상 첫 장에서만 시작한다.
        return target.currentId() == null ? target.first() : target.currentId() == subtopicId;
    }
}
