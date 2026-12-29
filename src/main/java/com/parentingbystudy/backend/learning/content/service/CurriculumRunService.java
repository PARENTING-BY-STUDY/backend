package com.parentingbystudy.backend.learning.content.service;

import com.parentingbystudy.backend.document.service.CurriculumAttemptService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.integration.ai.client.ConceptGraphClient;
import com.parentingbystudy.backend.integration.ai.dto.ConceptGraphResponse;
import com.parentingbystudy.backend.learning.content.service.CurriculumSource.Candidate;
import com.parentingbystudy.backend.learning.content.service.CurriculumSource.Concept;
import com.parentingbystudy.backend.learning.content.service.CurriculumSource.Prerequisite;
import com.parentingbystudy.backend.learning.content.service.CurriculumSource.Reason;
import com.parentingbystudy.backend.learning.content.service.CurriculumSource.Unit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;

import java.util.Optional;

// 대기 중인 커리큘럼 작업 실행 (DOC-API-013)
// @Transactional 금지: AI 응답을 기다리는 동안 DB 연결을 잡게 됨
@Slf4j
@Service
@RequiredArgsConstructor
public class CurriculumRunService {

    // 작업 시작·실패 기록
    private final CurriculumAttemptService attemptService;
    // AI 서버에서 개념 분석 결과 조회
    private final ConceptGraphClient conceptGraphClient;
    // 소주제 구성·저장
    private final CurriculumSaveService saveService;

    // 멈춘 작업을 먼저 정리하고, 실행할 수 있는 작업을 등록된 순서대로 처리
    public void runPending() {
        recoverStalled();

        for (long attemptId : attemptService.findRunnableIds()) {
            try {
                run(attemptId);
            } catch (RuntimeException exception) {
                // 한 작업이 실패해도 다음 작업은 계속
                log.error("커리큘럼 작업 상태 저장 실패. attemptId={}, cause={}",
                        attemptId, exception.getClass().getSimpleName());
            }
        }
    }

    // 처리 중에 멈춘 작업을 실패로 기록 → 자동 재시도 또는 실패 확정
    private void recoverStalled() {
        for (long attemptId : attemptService.findStalledIds()) {
            try {
                // 그사이 끝난 작업이면 false라서 로그를 남기지 않음
                if (attemptService.failStalled(attemptId)) {
                    log.warn("커리큘럼 작업 시간 초과. attemptId={}", attemptId);
                }
            } catch (RuntimeException exception) {
                // 한 작업의 기록이 실패해도 계속하고, 5초 뒤 다시 시도
                log.error("커리큘럼 시간 초과 상태 저장 실패. attemptId={}, cause={}",
                        attemptId, exception.getClass().getSimpleName());
            }
        }
    }

    // 작업 1개 처리: 시작 → 조회 → 저장
    private void run(long attemptId) {
        Optional<Long> startedSourceId = attemptService.start(attemptId);
        // 이미 시작된 작업은 건너뜀
        if (startedSourceId.isEmpty()) {
            return;
        }

        long sourceId = startedSourceId.get();
        try {
            ConceptGraphResponse graph = conceptGraphClient.getConceptGraph(sourceId);
            // 완료 기록까지 함께 저장
            saveService.save(attemptId, toSource(graph));
        } catch (RuntimeException exception) {
            Failure failure = toFailure(exception);
            // 예외 메시지에는 자료 내용이 있을 수 있어 종류만 기록
            log.warn("커리큘럼 작업 실패: {} sourceId={}, attemptId={}, failureCode={}, cause={}",
                    failure.reason, sourceId, attemptId, failure.code, exception.getClass().getSimpleName());
            attemptService.fail(attemptId, failure.code, failure.reason);
        }
    }

    // 오류 종류에 맞는 실패 코드 선택
    private static Failure toFailure(RuntimeException exception) {
        // AI 서버 조회 오류
        if (exception instanceof BusinessException businessException) {
            return switch (businessException.getErrorCode()) {
                case AI_SERVICE_UNAVAILABLE -> Failure.AI_UNAVAILABLE;
                case DOCUMENT_NOT_FOUND -> Failure.NO_ANALYSIS;
                default -> Failure.SERVER_ERROR;
            };
        }
        // 일시적인 DB 오류 (잠금 대기, 연결 끊김 등)
        if (exception instanceof TransientDataAccessException
                || exception instanceof DataAccessResourceFailureException
                || exception instanceof TransactionException
                // 저장 중 연결이 끊긴 경우
                || exception.getCause() instanceof org.hibernate.TransactionException) {
            return Failure.DATABASE_UNAVAILABLE;
        }
        // 예상하지 못한 오류
        return Failure.SERVER_ERROR;
    }

    // AI 응답을 소주제 구성용 데이터로 변환
    private static CurriculumSource toSource(ConceptGraphResponse graph) {
        return new CurriculumSource(
                graph.concepts().stream()
                        .map(concept -> new Concept(concept.key(), concept.name()))
                        .toList(),
                graph.prerequisites().stream()
                        .map(relation -> new Prerequisite(relation.beforeKey(), relation.afterKey()))
                        .toList(),
                graph.sourceUnits().stream()
                        .map(unit -> new Unit(unit.key(), unit.title(), unit.titleMissing(), unit.conceptKeys()))
                        .toList(),
                // 정해지지 않은 제안 사유가 오면 예외 발생
                graph.unitCandidates().stream()
                        .map(candidate -> new Candidate(Reason.valueOf(candidate.reasonCode()),
                                candidate.unitKeys(), candidate.conceptKeys()))
                        .toList()
        );
    }

    // DB에 저장할 실패 코드와 사유
    private enum Failure {
        // 자동 재시도
        AI_UNAVAILABLE(ErrorCode.AI_SERVICE_UNAVAILABLE.name(), "AI 서버에서 개념 분석 결과를 받지 못했습니다."),
        DATABASE_UNAVAILABLE("DATABASE_UNAVAILABLE", "일시적인 DB 오류로 커리큘럼을 저장하지 못했습니다."),
        // 재시도 없이 실패 확정
        NO_ANALYSIS(ErrorCode.AI_INPUT_UNPROCESSABLE.name(), "개념 분석 결과가 없습니다."),
        SERVER_ERROR(ErrorCode.INTERNAL_SERVER_ERROR.name(), "커리큘럼 처리 중 서버 오류가 발생했습니다.");

        private final String code;
        private final String reason;

        Failure(String code, String reason) {
            this.code = code;
            this.reason = reason;
        }
    }
}