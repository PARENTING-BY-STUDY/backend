package com.parentingbystudy.backend.schedule.service;

import com.parentingbystudy.backend.document.service.DocumentAiFallbackService.DocumentReady;
import com.parentingbystudy.backend.schedule.repository.ScheduleSubjectProgressRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
public class SubtopicResumeListener {

    private final ScheduleSubjectProgressRepository subjects;
    private final SubtopicWaitingService waitingService;

    // 원본 잠금을 해제한 후 회원별로 새 트랜잭션에서 재개 여부를 판단한다. (SCH-API-002, AI-API-006)
    @TransactionalEventListener
    public void onDocumentReady(DocumentReady event) {
        for (var game : subjects.findWaitingGames(event.sourceId())) {
            waitingService.resumeIfWaiting(game.memberId(), game.gameId());
        }
    }
}
