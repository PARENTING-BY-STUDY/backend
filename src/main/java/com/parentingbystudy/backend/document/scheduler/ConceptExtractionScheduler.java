package com.parentingbystudy.backend.document.scheduler;

import com.parentingbystudy.backend.document.service.ConceptExtractionRunService;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// 개념 추출 작업 예약 실행 (AI-API-002)
@Component
@RequiredArgsConstructor
public class ConceptExtractionScheduler {

    private final ConceptExtractionRunService runService;

    // 응답을 기다리는 동안 다른 예약 작업이 멈추지 않도록 fixedRate를 사용한다.
    @Scheduled(fixedRateString = "${app.concept-extraction.check-interval}")
    public void runPending() {
        runService.runPending();
    }
}
