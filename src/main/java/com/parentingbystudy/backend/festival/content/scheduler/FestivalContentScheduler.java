package com.parentingbystudy.backend.festival.content.scheduler;

import com.parentingbystudy.backend.festival.content.service.FestivalContentRunService;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// 수확제 문제 생성 예약 실행 (AI-API-004)
@Component
@RequiredArgsConstructor
public class FestivalContentScheduler {

    private final FestivalContentRunService runService;
    private final AtomicBoolean running = new AtomicBoolean();

    // AI 응답을 기다리는 동안 같은 수확제를 중복 요청하지 않도록 이전 실행이 끝나지 않았으면 건너뛴다.
    @Scheduled(fixedRateString = "${app.festival-content.check-interval}")
    public void runPending() {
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
