package com.parentingbystudy.backend.document.service;

import com.parentingbystudy.backend.document.cleanup.SourceCleanupService;
import com.parentingbystudy.backend.document.dto.response.DocumentDeletionResponse;
import com.parentingbystudy.backend.document.dto.response.DocumentProcessingStatusResponse.Status;
import com.parentingbystudy.backend.document.entity.MemberMaterial;
import com.parentingbystudy.backend.document.repository.DocumentActivityRepository;
import com.parentingbystudy.backend.document.repository.DocumentStatusQueryRepository;
import com.parentingbystudy.backend.document.repository.DocumentStatusQueryRepository.LatestAttempt;
import com.parentingbystudy.backend.document.repository.MemberMaterialRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import com.parentingbystudy.backend.learning.content.service.NoteArchiveService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

import java.time.Clock;
import java.util.Map;

// 과목 삭제 (DOC-API-002)
@Service
@RequiredArgsConstructor
public class DocumentDeleteService {

    // 과목 조회, 삭제 가능 여부 확인
    private final MemberMaterialRepository memberMaterialRepository;
    private final DocumentActivityRepository documentActivityRepository;
    private final DocumentStatusQueryRepository statusQueryRepository;

    // 정리 노트 보관, 한도 잠금 해제
    private final NoteArchiveService noteArchiveService;
    private final DocumentLimitService documentLimitService;

    // 원본 정리 예약
    private final SourceCleanupService sourceCleanupService;

    // 권한 확인, 중복 요청 방지
    private final ResourceAccessService resourceAccessService;
    private final IdempotencyService idempotencyService;
    private final Clock clock;

    // 과목 삭제 요청 처리 (같은 요청 키 재전송 시 처음 응답 반환)
    @Transactional
    public IdempotencyResult<JsonNode> delete(long memberId, String key, long documentId) {
        String operation = "DELETE /v1/documents/" + documentId;
        return idempotencyService.execute(memberId, key, false, operation, documentId, Map.of(),
                () -> resourceAccessService.requireDocument(memberId, documentId),
                () -> new IdempotencyResult<>(HttpStatus.OK.value(), remove(memberId, documentId)));
    }

    // 정리 노트 보관 후 과목 삭제
    private DocumentDeletionResponse remove(long memberId, long documentId) {
        // 1. 동시 요청 방지 잠금 (회원 → 딸 → 과목 순)
        documentLimitService.lockMember(memberId);
        documentActivityRepository.lockCurrentDaughter(memberId);
        MemberMaterial material = findActiveMaterial(memberId, documentId);

        // 2. 삭제 가능 여부 확인
        requireNoActivity(documentId);
        requireProcessingFinished(documentId);

        // 3. 정리 노트 보관, 과목 삭제
        long archivedNoteId = noteArchiveService.archive(documentId);
        long sourceId = material.getSource().getSourceId();
        material.remove(clock.instant());

        // 4. 한도 이내 시 남은 과목 잠금 해제
        documentLimitService.unlockIfWithinLimit(memberId);

        // 5. 마지막 보유자 삭제 시 원본 정리 예약
        memberMaterialRepository.flush();
        sourceCleanupService.registerIfUnowned(sourceId);
        return DocumentDeletionResponse.of(documentId, archivedNoteId);
    }

    // 삭제할 과목 조회 (이미 삭제된 과목은 404)
    private MemberMaterial findActiveMaterial(long memberId, long documentId) {
        return memberMaterialRepository.findForUpdateByMaterialIdAndMemberId(documentId, memberId)
                .filter(material -> !material.isRemoved())
                .orElseThrow(() -> new BusinessException(ErrorCode.DOCUMENT_NOT_FOUND));
    }

    // 행동 진행 중 삭제 불가 (409)
    private void requireNoActivity(long documentId) {
        if (documentActivityRepository.hasActivityInProgress(documentId)) {
            throw new BusinessException(ErrorCode.SLOT_STATE_INVALID,
                    "학습이 진행 중인 과목은 삭제할 수 없습니다.", null);
        }
    }

    // 자료 처리 중 삭제 불가 (409)
    private void requireProcessingFinished(long documentId) {
        LatestAttempt latest = statusQueryRepository.findLatestInitialAttempt(documentId)
                .orElseThrow(() -> new IllegalStateException(
                        "과목 삭제 실패: DB에 자료 처리 기록 없음 (documentId=" + documentId + ")"));

        Status status = DocumentStatusRule.decide(latest);
        if (status != Status.READY && status != Status.FAILED) {
            throw new BusinessException(ErrorCode.DOCUMENT_PROCESSING);
        }
    }
}