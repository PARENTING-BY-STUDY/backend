package com.parentingbystudy.backend.document.service;

import com.parentingbystudy.backend.document.dto.response.DocumentProcessingStatusResponse.Status;
import com.parentingbystudy.backend.document.dto.response.DocumentProcessingStatusResponse.Curriculum;
import com.parentingbystudy.backend.document.dto.response.DocumentProcessingStatusResponse.Subtopic;
import com.parentingbystudy.backend.document.dto.response.DocumentProcessingStatusResponse;
import com.parentingbystudy.backend.document.entity.SourceProcessingStage;
import com.parentingbystudy.backend.document.entity.SourceProcessingStatus;
import com.parentingbystudy.backend.document.repository.DocumentStatusQueryRepository;
import com.parentingbystudy.backend.document.repository.DocumentStatusQueryRepository.LatestAttempt;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class DocumentProcessingStatusService {

    private final ResourceAccessService resourceAccessService;
    private final DocumentStatusQueryRepository queryRepository;

    //과목의 처리 상태를 판정하고, 커리큘럼은 READY일 때만 담는다. (DOC-API-017)

    @Transactional(readOnly = true)
    public DocumentProcessingStatusResponse getProcessingStatus(long memberId, long documentId) {

        // 1. 소유권·삭제 확인
        resourceAccessService.requireDocument(memberId, documentId);

        // 2. 최근 시도 조회 (0건은 데이터 이상 → 500, 메시지는 로그 전용)
        LatestAttempt attempt = queryRepository.findLatestInitialAttempt(documentId)
                .orElseThrow(() -> new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR,
                        "처리 시도 기록 없음: documentId=" + documentId, List.of()));

        // 3. 상태 판정
        String responseId = String.valueOf(documentId);
        Status status = decideStatus(attempt);

        // 4. 상태별 응답 생성 (READY만 커리큘럼, FAILED만 실패 정보)
        return switch (status) {
            case READY -> new DocumentProcessingStatusResponse(
                    responseId, status, loadCurriculum(documentId), null, null);
            case FAILED -> new DocumentProcessingStatusResponse(
                    responseId, status, null, attempt.stage(), attempt.failureCode());
            case QUEUED, PROCESSING -> new DocumentProcessingStatusResponse(
                    responseId, status, null, null, null);
        };
    }

    private Status decideStatus(LatestAttempt attempt) {
        // QUEUED: 첫 색인 대기
        if (attempt.stage() == SourceProcessingStage.INDEXING
                && attempt.status() == SourceProcessingStatus.PENDING
                && attempt.attemptNo() == 1) {
            return Status.QUEUED;
        }

        // READY: 마지막 단계 완료 반영, 남은 작업 없음
        if (attempt.stage() == SourceProcessingStage.CONTENT_GENERATION
                && attempt.status() == SourceProcessingStatus.COMPLETED
                && attempt.applied()
                && !attempt.hasOpenAttempt()) {
            return Status.READY;
        }
        // FAILED: 반영된 실패 (반영 전 실패는 처리 중)
        if (attempt.status() == SourceProcessingStatus.FAILED && attempt.applied()) {
            return Status.FAILED;
        }
        // PROCESSING: 그 밖의 모든 경우
        return Status.PROCESSING;
    }

    // 소주제 행 → 응답 형식 변환 (sortNo → position)
    private Curriculum loadCurriculum(long documentId) {
        List<Subtopic> subtopics = queryRepository.findSubtopics(documentId).stream()
                .map(row -> new Subtopic(String.valueOf(row.subtopicId()), row.title(), row.sortNo()))
                .toList();
        return new Curriculum(subtopics);
    }
}
