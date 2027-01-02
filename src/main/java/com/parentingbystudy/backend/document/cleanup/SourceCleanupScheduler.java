package com.parentingbystudy.backend.document.cleanup;

import com.parentingbystudy.backend.document.cleanup.SourceCleanupRepository.CleanupTarget;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// 원본 정리 예약 실행 (DOC-API-002)
@Slf4j
@Component
@RequiredArgsConstructor
public class SourceCleanupScheduler {

    private final SourceCleanupService cleanupService;

    // 1시간마다 파일 정리 후 그래프 삭제
    @Scheduled(fixedDelayString = "${app.source-cleanup.check-interval}")
    public void runPending() {
        for (CleanupTarget target : cleanupService.findRunnable()) {
            run(target, () -> cleanupService.clean(target));
        }
        for (CleanupTarget target : cleanupService.findPendingGraphs()) {
            run(target, () -> cleanupService.deleteGraph(target));
        }
    }

    // 정리 작업 1건 실행 (실패 시 기록 후 다음 작업으로 진행)
    private void run(CleanupTarget target, Runnable cleanup) {
        try {
            cleanup.run();
        } catch (RuntimeException exception) {
            String cause = exception.getClass().getSimpleName();
            log.error("원본 정리 실패. sourceId={}, cause={}", target.sourceId(), cause);
            cleanupService.fail(target.cleanupId(), cause);
        }
    }
}
