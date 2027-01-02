package com.parentingbystudy.backend.document.service;

import com.parentingbystudy.backend.document.cleanup.SourceCleanupService;
import com.parentingbystudy.backend.document.dto.response.DocumentProcessingStatusResponse.Status;
import com.parentingbystudy.backend.document.dto.response.DocumentUploadResponse;
import com.parentingbystudy.backend.document.entity.FileFormat;
import com.parentingbystudy.backend.document.entity.MemberMaterial;
import com.parentingbystudy.backend.document.entity.Source;
import com.parentingbystudy.backend.document.entity.SourceProcessingAttempt;
import com.parentingbystudy.backend.document.repository.*;
import com.parentingbystudy.backend.document.repository.DocumentStatusQueryRepository.LatestAttempt;
import com.parentingbystudy.backend.document.storage.SourceFileStorage;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import com.parentingbystudy.backend.global.security.ResourceAccessRepository;
import com.parentingbystudy.backend.learning.progress.service.SubjectProgressService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.unit.DataSize;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.JsonNode;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class DocumentUploadService {

    private static final String UPLOAD_OPERATION = "POST /v1/documents";
    private final SourceRepository sourceRepository;
    private final MemberMaterialRepository memberMaterialRepository;
    private final SourceProcessingAttemptRepository attemptRepository;
    private final ResourceAccessRepository resourceAccessRepository;
    private final SubjectProgressService subjectProgressService;

    private final DocumentStatusQueryRepository statusQueryRepository;
    private final DocumentAiFallbackRepository fallbackRepository;
    private final DocumentLimitService documentLimitService;
    private final DocumentRestoreService documentRestoreService;
    private final IdempotencyService idempotencyService;

    private final PdfInspector pdfInspector;
    private final ContentHasher contentHasher;
    private final SourceFileStorage sourceFileStorage;
    private final SourceCleanupService sourceCleanupService;
    private final Clock clock;

    private final long freeMaxBytes;
    private final long paidMaxBytes;
    private final int freeMaxPages;
    private final int paidMaxPages;

    public DocumentUploadService(

            DocumentStatusQueryRepository statusQueryRepository,
            DocumentAiFallbackRepository fallbackRepository,
            DocumentLimitService documentLimitService,
            DocumentRestoreService documentRestoreService,
            IdempotencyService idempotencyService,
            SourceRepository sourceRepository,
            MemberMaterialRepository memberMaterialRepository,
            SourceProcessingAttemptRepository attemptRepository,
            ResourceAccessRepository resourceAccessRepository,
            SubjectProgressService subjectProgressService,

            PdfInspector pdfInspector,
            ContentHasher contentHasher,
            SourceFileStorage sourceFileStorage,
            SourceCleanupService sourceCleanupService,
            Clock clock,

            @Value("${app.document.max-file-size-free}") String freeMaxSize,
            @Value("${app.document.max-file-size-paid}") String paidMaxSize,
            @Value("${app.document.max-pdf-pages-free}") int freeMaxPages,
            @Value("${app.document.max-pdf-pages-paid}") int paidMaxPages) {

        this.sourceRepository = sourceRepository;
        this.memberMaterialRepository = memberMaterialRepository;
        this.attemptRepository = attemptRepository;
        this.resourceAccessRepository = resourceAccessRepository;
        this.statusQueryRepository = statusQueryRepository;
        this.fallbackRepository = fallbackRepository;
        this.documentLimitService = documentLimitService;
        this.documentRestoreService = documentRestoreService;
        this.idempotencyService = idempotencyService;
        this.subjectProgressService = subjectProgressService;
        this.pdfInspector = pdfInspector;
        this.contentHasher = contentHasher;
        this.sourceFileStorage = sourceFileStorage;
        this.sourceCleanupService = sourceCleanupService;
        this.clock = clock;
        this.freeMaxBytes = DataSize.parse(freeMaxSize).toBytes();
        this.paidMaxBytes = DataSize.parse(paidMaxSize).toBytes();
        this.freeMaxPages = freeMaxPages;
        this.paidMaxPages = paidMaxPages;
    }

    // 학습 자료 업로드. 같은 요청 재전송 시 처음 응답을 반환한다. (DOC-API-012)
    @Transactional
    public IdempotencyResult<JsonNode> upload(long memberId, String key, MultipartFile file) {
        String fileName = requirePdfFileName(file);
        String contentHash = contentHasher.hash(file);

        // 같은 요청 키로 다른 파일 전송 시 거절한다.
        Map<String, String> input = Map.of("contentHash", contentHash, "fileName", fileName);
        return idempotencyService.execute(memberId, key, true, UPLOAD_OPERATION, null, input,
                () -> {
                },
                () -> new IdempotencyResult<>(HttpStatus.ACCEPTED.value(),
                        register(memberId, file, fileName, contentHash)));
    }

    // 원본, 과목, 진도를 함께 저장한다. 하나라도 실패 시 모두 취소한다. (DOC-API-012, DOC-API-013)
    private DocumentUploadResponse register(
            long memberId, MultipartFile file, String fileName, String contentHash) {

        // 1. 구독별 용량 한도
        boolean paid = resourceAccessRepository.subscriptionActive(memberId, clock.instant());
        if (file.getSize() > (paid ? paidMaxBytes : freeMaxBytes)) {
            throw new BusinessException(ErrorCode.FILE_TOO_LARGE);
        }

        // 2. 본인 중복 업로드 확인 (한도 검사보다 먼저)
        documentLimitService.lockMember(memberId);
        Source existing = sourceRepository.findForUpdateByContentHash(contentHash).orElse(null);
        MemberMaterial owned = existing == null ? null
                : memberMaterialRepository.findByMemberIdAndSource(memberId, existing).orElse(null);
        if (owned != null && !owned.isRemoved()) {
            throw new BusinessException(ErrorCode.DOCUMENT_ALREADY_UPLOADED);
        }

        // 3. 구독별 과목 수 한도 (학습 완료 과목 복원 시 제외)
        if (owned != null) {
            documentLimitService.requireRestorable(owned);
        } else {
            documentLimitService.requireAvailable(memberId);
        }

        // 4. 원본 등록. 이미 등록된 파일은 재사용하고, 쪽수 한도는 똑같이 적용한다.
        int maxPages = paid ? paidMaxPages : freeMaxPages;
        Source source = existing;
        if (source == null) {
            source = registerSource(file, contentHash, maxPages);
        } else {
            requirePageLimit(source.getPdfPageCount(), maxPages);
            // 7일 안에 재업로드 시 원본 정리 취소
            sourceCleanupService.cancel(source.getSourceId(), file, contentHash);
        }

        // 5. 삭제 후 재업로드 시 기존 과목 복원, 아닐 시 과목과 진도 생성
        boolean restored = owned != null;
        MemberMaterial material = owned;
        if (restored) {
            documentRestoreService.restore(material);
        } else {
            material = memberMaterialRepository.save(
                    new MemberMaterial(memberId, source, fileName, clock.instant()));
            subjectProgressService.createProgress(material.getMaterialId());
        }

        // 6. 재사용한 원본의 처리 실패 시 실패한 단계부터 다시 예약한다.
        retryIfFailed(source.getSourceId(), material.getMaterialId());

        Status status = DocumentStatusRule.decide(findLatestAttempt(material.getMaterialId()));
        // 재업로드한 과목의 학습 완료 여부 확인
        boolean learningCompleted = restored
                && memberMaterialRepository.isLearningCompleted(material.getMaterialId());
        return DocumentUploadResponse.of(material.getMaterialId(), status, restored, learningCompleted);
    }

    // 새 원본을 저장하고 색인을 예약한다.
    private Source registerSource(MultipartFile file, String contentHash, int maxPages) {
        // 검사 시간을 원문 추출 이력에 남긴다.
        Instant inspectionStartedAt = clock.instant();
        int pageCount = pdfInspector.inspect(file);
        Instant inspectionFinishedAt = clock.instant();
        requirePageLimit(pageCount, maxPages);

        String storageKey = sourceFileStorage.storePdf(file, contentHash);
        // 저장 중 다른 회원이 같은 파일 등록 시 그 원본을 사용한다.
        Source registered = sourceRepository.findByContentHash(contentHash).orElse(null);
        if (registered != null) {
            return registered;
        }

        Source source = sourceRepository.save(new Source(
                contentHash, FileFormat.PDF, file.getSize(), pageCount, storageKey));
        Instant registeredAt = clock.instant();
        // 원문 추출은 완료, 색인은 대기로 기록한다.
        attemptRepository.saveAll(List.of(
                SourceProcessingAttempt.completedTextExtraction(
                        source, 1, inspectionStartedAt, inspectionFinishedAt, registeredAt),
                SourceProcessingAttempt.pendingIndexing(source, 1, registeredAt)));
        return source;
    }

    private void retryIfFailed(long sourceId, long materialId) {
        // 동시 업로드 시에도 재시도는 한 번만 예약한다.
        sourceRepository.findForUpdateBySourceId(sourceId);
        LatestAttempt attempt = findLatestAttempt(materialId);
        if (DocumentStatusRule.decide(attempt) == Status.FAILED) {
            fallbackRepository.enqueue(sourceId, attempt.stage().name(), clock.instant());
        }
    }

    private LatestAttempt findLatestAttempt(long materialId) {
        return statusQueryRepository.findLatestInitialAttempt(materialId)
                .orElseThrow(() -> new IllegalStateException("처리 시도 기록 없음: documentId=" + materialId));
    }

    private static void requirePageLimit(int pageCount, int maxPages) {
        if (pageCount > maxPages) {
            throw new BusinessException(ErrorCode.PDF_PAGE_LIMIT_EXCEEDED);
        }
    }

    private String requirePdfFileName(MultipartFile file) {
        if (file == null || file.isEmpty() || file.getOriginalFilename() == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }

        // 경로를 뺀 파일명만 과목 이름으로 사용한다.
        String originalName = file.getOriginalFilename().replace('\\', '/');
        String fileName = originalName.substring(originalName.lastIndexOf('/') + 1);
        if (fileName.isBlank() || fileName.indexOf('\0') >= 0) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }
        if (!fileName.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
            throw new BusinessException(ErrorCode.FILE_TYPE_UNSUPPORTED);
        }
        return fileName;
    }
}
