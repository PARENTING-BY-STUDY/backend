package com.parentingbystudy.backend.learning.content.scheduler;

import com.parentingbystudy.backend.learning.content.service.ContentGenerationRunService;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// 콘텐츠 생성 작업 예약 실행 (AI-API-003)
@Component
@RequiredArgsConstructor
public class ContentGenerationScheduler {

    private final ContentGenerationRunService runService;

    @Scheduled(fixedDelayString = "${app.content-generation.check-interval}")
    public void runPending() {
        runService.runPending();
    }

}
