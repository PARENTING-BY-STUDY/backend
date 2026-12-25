package com.parentingbystudy.backend.document.scheduler;

import com.parentingbystudy.backend.document.service.IndexingRunService;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// 색인 요청 예약 실행 (DOC-API-012)
@Component
@RequiredArgsConstructor
public class IndexingScheduler {

    private final IndexingRunService runService;

    // 요청 실패 시 재시도할 수 있도록 주기적으로 확인한다.
    @Scheduled(fixedDelayString = "${app.indexing.check-interval}")
    public void runPending() {
        runService.runPending();
    }
}
