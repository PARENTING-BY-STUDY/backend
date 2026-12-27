package com.parentingbystudy.backend.learning.content.scheduler;

import com.parentingbystudy.backend.learning.content.service.ContentGenerationRunService;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicBoolean;

// 콘텐츠 생성 작업 예약 실행 (AI-API-003)
@Component
@RequiredArgsConstructor
public class ContentGenerationScheduler {

    private final ContentGenerationRunService runService;

    // 실행 중 여부
    private final AtomicBoolean running = new AtomicBoolean();

    // 응답을 기다리는 동안 다른 예약 작업이 멈추지 않도록 fixedRate를 사용한다.
    @Scheduled(fixedRateString = "${app.content-generation.check-interval}")
    public void runPending() {
        // AI 요청이 겹치지 않도록 이전 실행이 끝나지 않았으면 건너뛴다.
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
