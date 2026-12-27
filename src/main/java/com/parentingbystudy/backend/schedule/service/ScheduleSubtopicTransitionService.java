package com.parentingbystudy.backend.schedule.service;

import com.parentingbystudy.backend.document.dto.response.DocumentProcessingStatusResponse.Status;
import com.parentingbystudy.backend.document.service.DocumentProcessingStatusService;
import com.parentingbystudy.backend.learning.progress.service.SubtopicEntryService;
import lombok.RequiredArgsConstructor;

import java.util.HashSet;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ScheduleSubtopicTransitionService {

    private final ScheduleSubtopicUsageService usageService;
    private final DocumentProcessingStatusService documentProcessingStatusService;
    private final SubtopicEntryService subtopicEntryService;

    // 달력 이동이 확정되는 시점의 진도 목록만 한 번 처리한다. 같은 달의 남은 칸은 영향을 받지 않는다. (SCH-API-002)
    @Transactional(propagation = Propagation.MANDATORY)
    public Set<Long> advanceAfterQuizLimit(long memberId, long gameId) {
        Set<Long> deferred = new HashSet<>();
        var subjects = usageService.findQuizLimitReachedSubjects(memberId, gameId);
        for (var subject : subjects) {
            long progressId = subject.getProgressId();
            long currentId = subject.getCurrentSubtopicId();
            Long nextId = subject.getNextSubtopicId();
            // 자료 생성이 끝나기 전에는 마지막 장인지 확정하지 않고 현재 장의 재사용도 막는다.
            if (documentProcessingStatusService.getProcessingStatus(memberId, subject.getDocumentId())
                    .status() != Status.READY) {
                deferred.add(progressId);
                continue;
            }
            if (nextId == null) {
                subtopicEntryService.completeLastSubtopic(memberId, progressId, currentId);
            } else if (!subtopicEntryService.advanceAfterQuizLimit(memberId, progressId, currentId, nextId)) {
                deferred.add(progressId);
            }
        }
        return deferred;
    }
}
