package com.parentingbystudy.backend.document.cleanup;

import com.parentingbystudy.backend.document.cleanup.SourceCleanupRepository.CleanupTarget;
import com.parentingbystudy.backend.document.repository.SourceRepository;
import com.parentingbystudy.backend.document.storage.SourceFileStorage;
import com.parentingbystudy.backend.integration.ai.client.ConceptGraphClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.Clock;
import java.time.Duration;
import java.util.List;

// 마지막 보유자가 삭제한 원본 정리 (DOC-API-002)
@Service
public class SourceCleanupService {

    // 최대 시도 횟수
    private static final int MAX_RETRIES = 3;

    // 정리 작업, 원본 잠금, 파일 삭제, 그래프 삭제
    private final SourceCleanupRepository cleanupRepository;
    private final SourceRepository sourceRepository;
    private final SourceFileStorage sourceFileStorage;
    private final ConceptGraphClient conceptGraphClient;

    // 현재 시각, 원본 보관 기간
    private final Clock clock;
    private final Duration gracePeriod;

    public SourceCleanupService(SourceCleanupRepository cleanupRepository,
                                SourceRepository sourceRepository,
                                SourceFileStorage sourceFileStorage,
                                ConceptGraphClient conceptGraphClient,
                                Clock clock,
                                @Value("${app.source-cleanup.grace-period}") Duration gracePeriod) {
        this.cleanupRepository = cleanupRepository;
        this.sourceRepository = sourceRepository;
        this.sourceFileStorage = sourceFileStorage;
        this.conceptGraphClient = conceptGraphClient;
        this.clock = clock;
        this.gracePeriod = gracePeriod;
    }

    // 1. 과목 삭제 시 정리 예약
    @Transactional(propagation = Propagation.MANDATORY)
    public void registerIfUnowned(long sourceId) {
        // 마지막 보유자 2명이 동시에 삭제해도 예약이 빠지지 않도록 잠근다.
        sourceRepository.findForUpdateBySourceId(sourceId);
        cleanupRepository.registerIfUnowned(sourceId, clock.instant());
    }

    // 2. 7일 안에 재업로드 시 정리 취소
    @Transactional(propagation = Propagation.MANDATORY)
    public void cancel(long sourceId, MultipartFile file, String contentHash) {
        if (cleanupRepository.cancel(sourceId)) {
            // 정리에 실패한 원본은 파일이 일부 지워졌을 수 있어 다시 저장한다.
            sourceFileStorage.storePdf(file, contentHash);
        }
    }

    // 3. 정리할 작업 조회 (삭제 후 7일 경과, 올해 수확제에 출제할 자료 제외)
    public List<CleanupTarget> findRunnable() {
        return cleanupRepository.findRunnable(clock.instant().minus(gracePeriod));
    }

    // 4. 본문·문제은행·파일 삭제, 그래프 삭제 예약
    @Transactional
    public void clean(CleanupTarget target) {
        // 재업로드와 정리가 동시에 실행되지 않도록 잠근다.
        sourceRepository.findForUpdateBySourceId(target.sourceId());

        // 재업로드로 취소된 작업은 건너뛴다.
        if (!cleanupRepository.isPending(target.cleanupId())) {
            return;
        }

        cleanupRepository.deleteContent(target.sourceId());
        sourceFileStorage.delete(target.targetKey());
        cleanupRepository.detach(target.sourceId());
        cleanupRepository.complete(target.cleanupId());
        cleanupRepository.registerGraph(target.sourceId(), clock.instant());
    }

    // 5. 예약된 그래프 삭제 작업 조회
    public List<CleanupTarget> findPendingGraphs() {
        return cleanupRepository.findPendingGraphs();
    }

    // 6. 그래프 삭제, 완료 기록
    public void deleteGraph(CleanupTarget target) {
        // 그래프 삭제는 롤백되지 않기에 4번을 커밋한 뒤 따로 실행한다.
        conceptGraphClient.deleteConceptGraph(target.sourceId());
        cleanupRepository.complete(target.cleanupId());
    }

    // 7. 정리 실패 기록
    @Transactional
    public void fail(long cleanupId, String reason) {
        cleanupRepository.recordFailure(cleanupId, reason, MAX_RETRIES);
    }
}
