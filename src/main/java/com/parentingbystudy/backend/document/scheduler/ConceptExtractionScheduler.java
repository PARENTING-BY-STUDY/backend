package com.parentingbystudy.backend.document.scheduler;

import com.parentingbystudy.backend.document.service.ConceptExtractionRunService;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicBoolean;

// 개념 추출 작업 예약 실행 (AI-API-002)
@Component
@RequiredArgsConstructor
public class ConceptExtractionScheduler {

    private final ConceptExtractionRunService runService;

    // 실행 중 여부
    private final AtomicBoolean running = new AtomicBoolean();

    // 일정 간격으로 대기 작업 확인
    @Scheduled(fixedRateString = "${app.concept-extraction.check-interval}")
    public void runPending() {
        // 중복 실행 방지
        if (!running.compareAndSet(false, true)) {
            return;
        }

        try {
            runService.runPending();
        } finally {
            running.set(false);
        }
    }
}
