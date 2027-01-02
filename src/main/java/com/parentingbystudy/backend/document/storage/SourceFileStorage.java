package com.parentingbystudy.backend.document.storage;

import com.parentingbystudy.backend.document.repository.SourceRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import jakarta.persistence.EntityManager;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.exception.SdkException;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.regex.Pattern;

// 업로드한 PDF 원본을 저장하고, 저장이 롤백되면 파일을 정리한다.
@Slf4j
@Component
public class SourceFileStorage {

    private static final Pattern CONTENT_HASH_PATTERN = Pattern.compile("[0-9a-f]{64}");

    private final Path uploadDir;
    private final S3SourceStorage s3SourceStorage;
    private final SourceRepository sourceRepository;
    private final EntityManager entityManager;
    private final TransactionTemplate cleanupTransaction;

    public SourceFileStorage(
            @Value("${app.document.upload-dir}") String uploadDir,
            S3SourceStorage s3SourceStorage,
            SourceRepository sourceRepository,
            EntityManager entityManager,
            PlatformTransactionManager transactionManager) {

        this.uploadDir = Path.of(uploadDir).toAbsolutePath().normalize();
        this.s3SourceStorage = s3SourceStorage;
        this.sourceRepository = sourceRepository;
        this.entityManager = entityManager;

        // 다른 요청이 등록한 원본을 보존하기 위해 롤백 후 새 트랜잭션에서 DB를 다시 확인한다.
        this.cleanupTransaction = new TransactionTemplate(transactionManager);
        this.cleanupTransaction.setPropagationBehavior(
                TransactionDefinition.PROPAGATION_REQUIRES_NEW
        );
    }

    // 업로드 트랜잭션 안에서 PDF를 저장하고 DB에 기록할 키를 반환한다. (DOC-API-012)
    @Transactional(propagation = Propagation.MANDATORY)
    public String storePdf(MultipartFile file, String contentHash) {
        if (contentHash == null || !CONTENT_HASH_PATTERN.matcher(contentHash).matches()) {
            throw new IllegalArgumentException("원본 해시는 소문자 16진수 64자리여야 합니다.");
        }

        // DB에는 파일 이름만 기록하고, 실제 파일은 업로드 폴더에 저장한다.
        String storageKey = contentHash + ".pdf";
        Path target = uploadDir.resolve(storageKey);

        // 같은 원본의 저장과 롤백 정리가 겹치지 않도록 잠근다.
        lockByHash(contentHash);
        if (!Files.isRegularFile(target)) {
            saveToUploadDir(file, contentHash, target);
        }

        // S3 저장 실패 시 업로드 취소
        s3SourceStorage.upload(storageKey, target);
        return storageKey;
    }

    // 업로드 폴더에 PDF 저장
    private void saveToUploadDir(MultipartFile file, String contentHash, Path target) {
        try {
            // 최종 PDF와 같은 폴더에 임시 파일을 만든다.
            Files.createDirectories(uploadDir);
            Path temporaryFile = Files.createTempFile(uploadDir, "source-", ".tmp");

            try {
                file.transferTo(temporaryFile);

                // 업로드가 롤백되면 최종 PDF의 삭제 여부를 확인하도록 등록한다.
                registerRollbackCleanup(contentHash, target);

                // 쓰기가 끝난 파일을 최종 경로로 한 번에 옮긴다.
                Files.move(temporaryFile, target, StandardCopyOption.ATOMIC_MOVE);
            } finally {
                // 쓰기나 이동에 실패해서 임시 파일이 남아 있으면 지운다.
                deleteTemporaryFile(temporaryFile);
            }
        } catch (IOException e) {
            log.error("원본 PDF 저장 실패. 저장 키={}", target.getFileName(), e);
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }
    }

    // 업로드 폴더에 없는 PDF를 S3에서 복원
    public void restoreIfMissing(String storageKey) {
        Path target = uploadDir.resolve(storageKey);
        if (!s3SourceStorage.isEnabled() || Files.isRegularFile(target)) {
            return;
        }

        try {
            Files.createDirectories(uploadDir);
            Path temporaryFile = Files.createTempFile(uploadDir, "source-", ".tmp");

            try {
                // 내려받기 완료 후 이동
                s3SourceStorage.download(storageKey, temporaryFile);
                Files.move(temporaryFile, target, StandardCopyOption.ATOMIC_MOVE);
            } finally {
                deleteTemporaryFile(temporaryFile);
            }
            log.info("S3에서 원본 PDF 복원. 저장 키={}", storageKey);
        } catch (IOException | SdkException e) {
            // 자동 재시도 대상
            log.error("S3 원본 PDF 복원 실패. 저장 키={}", storageKey, e);
            throw new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE);
        }
    }

    // 7일이 지난 원본 파일 삭제 (업로드 폴더, S3)
    public void delete(String storageKey) {
        try {
            Files.deleteIfExists(uploadDir.resolve(storageKey));
            s3SourceStorage.delete(storageKey);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // 같은 해시의 파일 저장과 롤백 정리가 겹치지 않도록 잠근다.
    private void lockByHash(String contentHash) {
        entityManager.createNativeQuery("""
                        SELECT CAST(pg_advisory_xact_lock(hashtextextended(:lockKey, 0)) AS text)
                        """)
                .setParameter("lockKey", "source-file:" + contentHash)
                .getSingleResult();
    }

    // 업로드가 롤백된 경우에만 최종 파일의 정리 여부를 확인한다.
    private void registerRollbackCleanup(String contentHash, Path target) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == TransactionSynchronization.STATUS_ROLLED_BACK) {
                    deleteIfUnreferenced(contentHash, target);
                }
            }
        });
    }

    // 업로드 롤백 후 같은 원본이 DB에 등록되어 있지 않을 때만 PDF를 삭제한다.
    private void deleteIfUnreferenced(String contentHash, Path target) {
        try {
            cleanupTransaction.executeWithoutResult(status -> {
                // 같은 원본을 저장하는 요청과 파일 삭제가 겹치지 않도록 잠근다.
                lockByHash(contentHash);

                // 다른 요청이 이미 등록한 원본 파일은 보존한다.
                if (sourceRepository.findByContentHash(contentHash).isPresent()) {
                    return;
                }

                try {
                    Files.deleteIfExists(target);
                    s3SourceStorage.delete(target.getFileName().toString());
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        } catch (RuntimeException e) {
            log.error("롤백 후 원본 PDF 정리 실패. 저장 키={}", target.getFileName(), e);
        }
    }

    // 파일 저장이나 이동 중 오류가 나서 남은 임시 파일을 정리한다.
    private void deleteTemporaryFile(Path temporaryFile) {
        try {
            Files.deleteIfExists(temporaryFile);
        } catch (IOException e) {
            log.warn("임시 업로드 파일 정리 실패. 파일명={}", temporaryFile.getFileName(), e);
        }
    }
}