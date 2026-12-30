package com.parentingbystudy.backend.document.storage;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

// 원본 PDF S3 보관
@Slf4j
@Component
public class S3SourceStorage {

    // 버킷 안 저장 폴더
    private static final String KEY_PREFIX = "uploads/";

    private final S3Client s3Client;
    private final String bucket;

    public S3SourceStorage(S3Client s3Client, @Value("${app.document.s3-bucket}") String bucket) {
        this.s3Client = s3Client;
        this.bucket = bucket;
    }

    // S3 사용 여부 (로컬은 미사용)
    public boolean isEnabled() {
        return !bucket.isBlank();
    }

    // S3에 PDF 저장
    public void upload(String storageKey, Path file) {
        if (!isEnabled()) {
            return;
        }

        try {
            s3Client.putObject(
                    request -> request.bucket(bucket).key(KEY_PREFIX + storageKey),
                    RequestBody.fromFile(file));
        } catch (SdkException e) {
            log.error("S3 원본 PDF 저장 실패. 저장 키={}", storageKey, e);
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }
    }

    // S3에서 PDF 내려받기
    public void download(String storageKey, Path target) throws IOException {
        try (InputStream content = s3Client.getObject(
                request -> request.bucket(bucket).key(KEY_PREFIX + storageKey))) {
            Files.copy(content, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (NoSuchKeyException e) {
            // 재시도 불필요
            log.error("S3에 원본 PDF 없음. 저장 키={}", storageKey);
            throw new BusinessException(ErrorCode.DOCUMENT_NOT_FOUND);
        }
    }

    // S3에서 PDF 삭제
    public void delete(String storageKey) {
        if (isEnabled()) {
            s3Client.deleteObject(request -> request.bucket(bucket).key(KEY_PREFIX + storageKey));
        }
    }
}