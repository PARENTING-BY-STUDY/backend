package com.parentingbystudy.backend.document.service;

import com.parentingbystudy.backend.daughter.core.entity.DaughterLifecycleState;
import com.parentingbystudy.backend.daughter.core.repository.DaughterRepository;
import com.parentingbystudy.backend.document.dto.response.DocumentListResponse;
import com.parentingbystudy.backend.document.dto.response.DocumentListResponse.Document;
import com.parentingbystudy.backend.document.dto.response.DocumentListResponse.Limit;
import com.parentingbystudy.backend.document.dto.response.DocumentListResponse.Progress;
import com.parentingbystudy.backend.document.repository.DocumentListQueryRepository;
import com.parentingbystudy.backend.document.repository.DocumentListQueryRepository.DocumentListRow;
import com.parentingbystudy.backend.document.repository.DocumentStatusQueryRepository;
import com.parentingbystudy.backend.document.repository.DocumentStatusQueryRepository.LatestAttempt;
import com.parentingbystudy.backend.document.repository.MemberMaterialRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.security.ResourceAccessRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.EnumSet;
import java.util.List;

@Service
@RequiredArgsConstructor
public class DocumentListService {
    // 육성 중인 딸 상태 (가출 중도 육성 중으로 봄)
    private static final EnumSet<DaughterLifecycleState> ACTIVE_DAUGHTER_STATES =
            EnumSet.of(DaughterLifecycleState.RAISING, DaughterLifecycleState.RUNAWAY);

    private final DocumentListQueryRepository listQueryRepository;
    private final DocumentStatusQueryRepository statusQueryRepository;
    private final MemberMaterialRepository memberMaterialRepository;
    // 유료 판정 (업로드 한도와 같은 기준)
    private final ResourceAccessRepository resourceAccessRepository;
    // 육성 중인 딸 유무만 읽는다 (daughter 도메인, 조회 전용)
    private final DaughterRepository daughterRepository;
    // 구독 기간 비교 기준 시각
    private final Clock clock;

    // 회원의 과목별 처리 상태·진도와 보유 한도를 조회한다. (DOC-API-001)
    @Transactional(readOnly = true)
    public DocumentListResponse getDocuments(long memberId) {

        // 1. 육성 중인 딸 유무 (없을 시 progress만 null, 과목 목록·한도는 그대로)
        boolean hasActiveDaughter =
                daughterRepository.existsByMemberIdAndLifecycleStateIn(memberId, ACTIVE_DAUGHTER_STATES);

        // 2. 과목 행을 응답 항목으로 변환 (세부는 toDocument)
        List<Document> documents = listQueryRepository.findActiveDocuments(memberId).stream()
                .map(row -> toDocument(row, hasActiveDaughter))
                .toList();

        // 3. limit: 잠긴 과목 포함 보유 수 / 유료 10·무료 1 (업로드와 같은 기준)
        long count = memberMaterialRepository.countByMemberIdAndRemovedAtIsNull(memberId);
        boolean paid = resourceAccessRepository.subscriptionActive(memberId, clock.instant());
        int max = paid ? DocumentConstants.PAID_MATERIAL_LIMIT : DocumentConstants.FREE_MATERIAL_LIMIT;

        // 4. selectionRequired: 응답 필드는 MVP, 판정은 고도화(SUB-API-002)
        //    MVP에는 구독 만료가 없어 항상 false
        return new DocumentListResponse(documents, new Limit(count, max), false);
    }

    private Document toDocument(DocumentListRow row, boolean hasActiveDaughter) {
        // 시도 0건은 데이터 이상 → 목록 전체 500, 메시지는 로그 전용
        LatestAttempt attempt = statusQueryRepository.findLatestInitialAttempt(row.materialId())
                .orElseThrow(() -> new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR,
                        "처리 시도 기록 없음: documentId=" + row.materialId(), List.of()));

        DocumentListResponse.Progress progress = hasActiveDaughter
                ? new Progress(row.unlockedChapterCount(), row.subtopicCount())
                : null;

        return new Document(String.valueOf(row.materialId()), row.materialName(),
                DocumentStatusRule.decide(attempt), row.quotaLocked(), progress);
    }
}
