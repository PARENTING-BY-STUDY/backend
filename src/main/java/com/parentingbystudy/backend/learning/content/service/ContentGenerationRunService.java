package com.parentingbystudy.backend.learning.content.service;

import com.parentingbystudy.backend.document.entity.SourceProcessingStage;
import com.parentingbystudy.backend.document.service.AiStageAttemptService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.integration.ai.client.SubtopicContentClient;
import com.parentingbystudy.backend.learning.content.repository.CurriculumRepository;
import com.parentingbystudy.backend.learning.content.repository.CurriculumRepository.SubtopicConcepts;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

// 대기 중인 콘텐츠 생성 작업 실행 (AI-API-003)
// 응답을 기다리는 동안 작업 행을 잠그지 않도록 @Transactional 없이 실행한다.
@Slf4j
@Service
public class ContentGenerationRunService {

    // 처리 단계, DB에 저장할 실패 코드와 사유
    private static final SourceProcessingStage STAGE = SourceProcessingStage.CONTENT_GENERATION;
    private static final String DATABASE_UNAVAILABLE = "DATABASE_UNAVAILABLE";
    private static final String REQUEST_FAILED = "학습 콘텐츠 생성 요청에 실패했습니다.";
    private static final String NO_SUBTOPIC = "학습 자료에 소주제가 없습니다.";
    private static final String TIMED_OUT = "학습 콘텐츠 생성 시간이 초과되었습니다.";

    // 작업 상태 기록, 소주제 조회, AI 서버 요청
    private final AiStageAttemptService attemptService;
    private final CurriculumRepository curriculums;
    private final SubtopicContentClient client;

    // 시간 초과 기준
    private final Duration stalledTimeout;

    public ContentGenerationRunService(AiStageAttemptService attemptService, CurriculumRepository curriculums,
                                       SubtopicContentClient client,
                                       @Value("${app.content-generation.stalled-timeout}") Duration stalledTimeout) {
        this.attemptService = attemptService;
        this.curriculums = curriculums;
        this.client = client;
        this.stalledTimeout = stalledTimeout;
    }

    // 시간 초과 작업 정리 → 대기 작업 실행
    public void runPending() {
        for (long attemptId : attemptService.findStalledIds(STAGE, stalledTimeout)) {
            log.warn("콘텐츠 생성 시간 초과. attemptId={}", attemptId);
            runSafely(attemptId, () ->
                    attemptService.fail(attemptId, ErrorCode.AI_SERVICE_UNAVAILABLE.name(), TIMED_OUT));
        }
        for (long attemptId : attemptService.findRunnableIds(STAGE)) {
            runSafely(attemptId, () -> run(attemptId));
        }
    }

    // 작업 실행: 시작 → 소주제마다 AI 서버 요청 (완료는 AI 서버가 기록)
    private void run(long attemptId) {
        Optional<Long> sourceId = attemptService.start(attemptId);
        // 다른 실행에서 먼저 시작한 작업은 건너뛴다.
        if (sourceId.isEmpty()) {
            return;
        }

        try {
            List<SubtopicConcepts> subtopics = curriculums.findSubtopics(sourceId.get());
            if (subtopics.isEmpty()) {
                attemptService.fail(attemptId, ErrorCode.INTERNAL_SERVER_ERROR.name(), NO_SUBTOPIC);
                return;
            }
            // 이미 만든 소주제도 요청한다. AI 서버가 생성은 건너뛰고 전체 완료 여부만 확인한다.
            for (SubtopicConcepts subtopic : subtopics) {
                client.requestGeneration(sourceId.get(), attemptId, subtopic.subtopicId(), subtopic.conceptKeys());
            }
        } catch (TransientDataAccessException | DataAccessResourceFailureException exception) {
            // 일시적인 DB 오류는 자동으로 재시도한다.
            attemptService.fail(attemptId, DATABASE_UNAVAILABLE, REQUEST_FAILED);
        } catch (RuntimeException exception) {
            ErrorCode code = exception instanceof BusinessException business
                    ? business.getErrorCode() : ErrorCode.INTERNAL_SERVER_ERROR;
            attemptService.fail(attemptId, code.name(), REQUEST_FAILED);
        }
    }

    // 상태 저장 실패 시 로그만 남기고 다음 작업 진행
    private static void runSafely(long attemptId, Runnable task) {
        try {
            task.run();
        } catch (RuntimeException exception) {
            log.error("콘텐츠 생성 작업 상태 저장 실패. attemptId={}, cause={}",
                    attemptId, exception.getClass().getSimpleName());
        }
    }
}
