package com.parentingbystudy.backend.document.service;

import com.parentingbystudy.backend.document.entity.FileFormat;
import com.parentingbystudy.backend.document.entity.MemberMaterial;
import com.parentingbystudy.backend.document.entity.Source;
import com.parentingbystudy.backend.document.entity.SourceProcessingAttempt;
import com.parentingbystudy.backend.document.repository.MemberMaterialRepository;
import com.parentingbystudy.backend.document.repository.SourceProcessingAttemptRepository;
import com.parentingbystudy.backend.document.repository.SourceRepository;
import com.parentingbystudy.backend.document.storage.SourceFileStorage;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.security.ResourceAccessRepository;
import com.parentingbystudy.backend.learning.progress.service.SubjectProgressService;
import jakarta.persistence.EntityManager;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.unit.DataSize;
import org.springframework.web.multipart.MultipartFile;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

@Service
public class DocumentUploadService {

    private final SourceRepository sourceRepository;
    private final MemberMaterialRepository memberMaterialRepository;
    private final SourceProcessingAttemptRepository attemptRepository;
    private final ResourceAccessRepository resourceAccessRepository;
    private final SubjectProgressService subjectProgressService;

    private final PdfInspector pdfInspector;
    private final ContentHasher contentHasher;
    private final SourceFileStorage sourceFileStorage;
    private final EntityManager entityManager;
    private final Clock clock;

    private final long freeMaxBytes;
    private final long paidMaxBytes;
    private final int freeMaxPages;
    private final int paidMaxPages;

    public DocumentUploadService(
            SourceRepository sourceRepository,
            MemberMaterialRepository memberMaterialRepository,
            SourceProcessingAttemptRepository attemptRepository,
            ResourceAccessRepository resourceAccessRepository,
            SubjectProgressService subjectProgressService,

            PdfInspector pdfInspector,
            ContentHasher contentHasher,
            SourceFileStorage sourceFileStorage,
            EntityManager entityManager,
            Clock clock,

            @Value("${app.document.max-file-size-free}") String freeMaxSize,
            @Value("${app.document.max-file-size-paid}") String paidMaxSize,
            @Value("${app.document.max-pdf-pages-free}") int freeMaxPages,
            @Value("${app.document.max-pdf-pages-paid}") int paidMaxPages) {

        this.sourceRepository = sourceRepository;
        this.memberMaterialRepository = memberMaterialRepository;
        this.attemptRepository = attemptRepository;
        this.resourceAccessRepository = resourceAccessRepository;
        this.subjectProgressService = subjectProgressService;
        this.pdfInspector = pdfInspector;
        this.contentHasher = contentHasher;
        this.sourceFileStorage = sourceFileStorage;
        this.entityManager = entityManager;
        this.clock = clock;
        this.freeMaxBytes = DataSize.parse(freeMaxSize).toBytes();
        this.paidMaxBytes = DataSize.parse(paidMaxSize).toBytes();
        this.freeMaxPages = freeMaxPages;
        this.paidMaxPages = paidMaxPages;
    }

    // 신규 PDF 등록. 1~7을 한 트랜잭션으로 처리 (DOC-API-012, DOC-API-013)
    @Transactional
    public RegistrationResult registerNewPdf(long memberId, MultipartFile file) {

        String fileName = requirePdfFileName(file);
        boolean paid = resourceAccessRepository.subscriptionActive(memberId, clock.instant());

        // 1. 용량·쪽수 검사. PDF를 열기 전에 구독별 용량 한도를 적용한다.
        long sizeBytes = file.getSize();

        if (sizeBytes > (paid ? paidMaxBytes : freeMaxBytes)) {
            throw new BusinessException(ErrorCode.FILE_TOO_LARGE);
        }

        // PDF를 읽을 수 있는지 검사한 시간을 원문 추출 시도 이력에 남긴다.
        Instant inspectionStartedAt = clock.instant();
        int pageCount = pdfInspector.inspect(file);
        Instant inspectionFinishedAt = clock.instant();

        if (pageCount > (paid ? paidMaxPages : freeMaxPages)) {
            throw new BusinessException(ErrorCode.PDF_PAGE_LIMIT_EXCEEDED);
        }

        // 2. 보유 과목 한도 검사
        String contentHash = contentHasher.hash(file);
        lockMemberUpload(memberId);
        long materialCount = memberMaterialRepository.countByMemberIdAndRemovedAtIsNull(memberId);

        if (materialCount >= (paid ? DocumentConstants.PAID_MATERIAL_LIMIT : DocumentConstants.FREE_MATERIAL_LIMIT)) {
            throw new BusinessException(ErrorCode.DOCUMENT_LIMIT_EXCEEDED);
        }

        // 3. 중복 원본 확인·파일 저장. 이미 등록된 원본은 파일을 쓰기 전에 신규 등록을 중단한다.
        requireNewSource(contentHash);
        String storageKey = sourceFileStorage.storePdf(file, contentHash);
        // 같은 파일의 저장 잠금을 기다리는 동안 다른 회원이 원본을 등록했을 수 있다.
        requireNewSource(contentHash);

        // 4. 공통 원본. 공통 원본은 파일 단위, 과목은 회원 단위로 저장한다.
        Source source = sourceRepository.save(new Source(
                contentHash, FileFormat.PDF, sizeBytes, pageCount, storageKey));
        Instant registeredAt = clock.instant();
        // 5. 회원 과목
        MemberMaterial material = memberMaterialRepository.save(
                new MemberMaterial(memberId, source, fileName, registeredAt));
        // 6. 진도. 과목 추가와 함께 진도 생성 (DOC-API-013)
        subjectProgressService.createProgress(material.getMaterialId());

        // 7. 처리 시도. PDF 검사 완료를 반영하고 첫 색인 시도를 대기로 등록한다. (DOC-API-012)
        attemptRepository.saveAll(List.of(
                SourceProcessingAttempt.completedTextExtraction(
                        source, 1, inspectionStartedAt, inspectionFinishedAt, registeredAt),
                SourceProcessingAttempt.pendingIndexing(source, 1, registeredAt)));

        // 업로드 응답의 documentId는 회원 과목 번호이다. (DOC-API-012)
        return new RegistrationResult(material.getMaterialId(), "QUEUED", false);
    }

    private String requirePdfFileName(MultipartFile file) {
        if (file == null || file.isEmpty() || file.getOriginalFilename() == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }

        // 경로가 포함된 이름은 마지막 파일명만 과목 이름으로 사용한다.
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

    private void lockMemberUpload(long memberId) {
        // 보유 수 확인부터 과목 저장까지 같은 회원의 업로드를 한 건씩 처리한다.
        entityManager.createNativeQuery("""
                        SELECT CAST(pg_advisory_xact_lock(hashtextextended(:lockKey, 0)) AS text)
                        """)
                .setParameter("lockKey", "document-upload:" + memberId)
                .getSingleResult();
    }

    private void requireNewSource(String contentHash) {
        if (sourceRepository.findByContentHash(contentHash).isPresent()) {
            throw new IllegalStateException("이미 등록된 공통 원본은 신규 등록 경로에서 처리할 수 없습니다.");
        }
    }

    public record RegistrationResult(long documentId, String status, boolean restored) {
    }
}
