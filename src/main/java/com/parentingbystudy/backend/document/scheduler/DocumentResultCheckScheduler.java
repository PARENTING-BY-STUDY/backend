package com.parentingbystudy.backend.document.scheduler;

import com.parentingbystudy.backend.document.service.DocumentResultCheckService;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// 콜백 누락 결과 반영 예약 실행 (AI-API-006)
@Component
@RequiredArgsConstructor
public class DocumentResultCheckScheduler {

    private final DocumentResultCheckService checkService;

    // 콜백이 오지 않아도 다음 단계로 넘어가도록 주기적으로 확인한다.
    @Scheduled(fixedDelayString = "${app.document-result.check-interval}")
    public void applyMissedResults() {
        checkService.applyMissedResults();
    }
}