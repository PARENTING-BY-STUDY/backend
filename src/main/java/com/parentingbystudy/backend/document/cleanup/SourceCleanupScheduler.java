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

    // 7일이 지난 원본을 주기적으로 확인해 정리
    @Scheduled(fixedDelayString = "${app.source-cleanup.check-interval}")
    public void runPending() {
        for (CleanupTarget target : cleanupService.findRunnable()) {
            try {
                cleanupService.clean(target);
            } catch (RuntimeException exception) {
                // 한 파일 삭제 실패 시 기록 후 다음 파일로 진행
                String cause = exception.getClass().getSimpleName();
                log.error("원본 정리 실패. sourceId={}, cause={}", target.sourceId(), cause);
                cleanupService.fail(target.cleanupId(), cause);
            }
        }
    }
}
