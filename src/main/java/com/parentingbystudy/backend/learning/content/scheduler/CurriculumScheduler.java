package com.parentingbystudy.backend.learning.content.scheduler;

import com.parentingbystudy.backend.learning.content.service.CurriculumRunService;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// 대기 중인 커리큘럼 작업을 주기적으로 실행한다. (DOC-API-013)
@Component
@RequiredArgsConstructor
public class CurriculumScheduler {

    private final CurriculumRunService runService;

    @Scheduled(fixedDelayString = "${app.curriculum.check-interval}")
    public void runPending() {
        runService.runPending();
    }
}
