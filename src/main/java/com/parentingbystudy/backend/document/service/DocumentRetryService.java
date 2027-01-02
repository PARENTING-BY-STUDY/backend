package com.parentingbystudy.backend.document.service;

import com.parentingbystudy.backend.document.dto.response.DocumentProcessingStatusResponse.RecoveryAction;
import com.parentingbystudy.backend.document.dto.response.DocumentProcessingStatusResponse.Status;
import com.parentingbystudy.backend.document.dto.response.DocumentRetryResponse;
import com.parentingbystudy.backend.document.entity.MemberMaterial;
import com.parentingbystudy.backend.document.repository.DocumentAiFallbackRepository;
import com.parentingbystudy.backend.document.repository.DocumentStatusQueryRepository;
import com.parentingbystudy.backend.document.repository.DocumentStatusQueryRepository.LatestAttempt;
import com.parentingbystudy.backend.document.repository.MemberMaterialRepository;
import com.parentingbystudy.backend.document.repository.SourceRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

import java.time.Clock;
import java.util.Map;

// 자료 처리 재시도 (DOC-API-003)
@Service
@RequiredArgsConstructor
public class DocumentRetryService {

    // 과목 조회, 원본 잠금
    private final MemberMaterialRepository memberMaterialRepository;
    private final SourceRepository sourceRepository;

    // 최근 작업 조회, 대기 작업 등록
    private final DocumentStatusQueryRepository statusQueryRepository;
    private final DocumentAiFallbackRepository fallbackRepository;

    // 보관 한도 검사
    private final DocumentLimitService documentLimitService;

    // 본인 과목 확인, 중복 요청 방지, 작업 등록 시각
    private final ResourceAccessService resourceAccessService;
    private final IdempotencyService idempotencyService;
    private final Clock clock;

    // 재시도 접수 (같은 요청 재전송 시 처음 응답 반환) (DOC-API-003)
    @Transactional
    public IdempotencyResult<JsonNode> retry(long memberId, String key, long documentId) {
        String operation = "POST /v1/documents/" + documentId + "/retries";
        return idempotencyService.execute(memberId, key, true, operation, documentId, Map.of(),
                () -> resourceAccessService.requireDocument(memberId, documentId),
                () -> new IdempotencyResult<>(HttpStatus.ACCEPTED.value(), register(memberId, documentId)));
    }

    // 실패한 단계부터 다시 처리할 대기 작업 등록 (이전 단계 결과는 유지)
    private DocumentRetryResponse register(long memberId, long documentId) {
        // 회원 → 원본 파일 순서로 잠금 (업로드와 같은 순서)
        documentLimitService.lockMember(memberId);

        // 잠금 대기 중 삭제된 과목은 404
        MemberMaterial material = memberMaterialRepository.findById(documentId)
                .filter(found -> !found.isRemoved())
                .orElseThrow(() -> new BusinessException(ErrorCode.DOCUMENT_NOT_FOUND));
        long sourceId = material.getSource().getSourceId();

        // 동시 재시도 시 작업이 두 번 등록되지 않도록 원본을 잠근다.
        sourceRepository.findForUpdateBySourceId(sourceId);

        LatestAttempt latest = statusQueryRepository.findLatestInitialAttempt(documentId)
                .orElseThrow(() -> new IllegalStateException("자료 처리 이력 없음: documentId=" + documentId));
        // 최종 실패한 자료만 재시도 허용
        if (DocumentStatusRule.decide(latest) != Status.FAILED) {
            throw new BusinessException(ErrorCode.DOCUMENT_NOT_FAILED);
        }
        // 파일 교체가 필요한 자료는 재시도 불가
        if (DocumentRecoveryRule.decide(latest) == RecoveryAction.REPLACE_FILE) {
            throw new BusinessException(ErrorCode.DOCUMENT_NOT_FAILED);
        }

        // 재시도 접수 시 다시 한도에 포함되므로 남은 한도 확인
        documentLimitService.requireAvailable(memberId);

        // 대기 작업만 등록 (실행은 스케줄러가 처리)
        fallbackRepository.enqueue(sourceId, latest.stage().name(), clock.instant());
        return DocumentRetryResponse.of(documentId, latest.stage());
    }
}
