package com.parentingbystudy.backend.document.entity;

import jakarta.persistence.*;
import lombok.Getter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.regex.Pattern;

// 업로드한 원본 파일의 메타데이터를 관리하는 공통 학습 자료 Entity
@Getter
@Entity
@Table(name = "tbl_source")
public class Source {

    // SHA-256 해시 형식 검증 (소문자 16진수 64자리)
    private static final Pattern CONTENT_HASH_PATTERN = Pattern.compile("^[0-9a-f]{64}$");

    // 공통 학습 자료의 고유 번호 (DB 자동 생성)
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "source_id")
    private Long sourceId;

    // 동일한 원본 자료를 식별하기 위한 SHA-256 해시값
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "content_hash", nullable = false, unique = true,
            columnDefinition = "char(64)", length = 64)
    private String contentHash;

    // 원본 파일 형식 (Enum 이름을 문자열로 저장)
    @Enumerated(EnumType.STRING)
    @Column(name = "file_format", nullable = false, length = 24)
    private FileFormat fileFormat;

    // 원본 파일 크기 (바이트 단위)
    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    // PDF 총 페이지 수 (PDF 외 형식은 null)
    @Column(name = "pdf_page_count")
    private Integer pdfPageCount;

    // 원본 파일의 저장 위치를 식별하는 키 (원본 정리 후 null)
    @Column(name = "original_storage_key", columnDefinition = "text")
    private String originalStorageKey;

    // JPA 조회용 기본 생성자. 검증 없이 객체를 생성하는 것을 제한
    protected Source() {
    }

    // 공통 학습 자료의 입력값을 검증하고 객체를 생성한다.
    public Source(String contentHash, FileFormat fileFormat, long sizeBytes, Integer pdfPageCount, String originalStorageKey) {

        if (contentHash == null || !CONTENT_HASH_PATTERN.matcher(contentHash).matches()) {
            throw new IllegalArgumentException("원본 해시는 소문자 16진수 64자리여야 합니다.");
        }

        if (fileFormat == null) {
            throw new IllegalArgumentException("파일 형식은 필수입니다.");
        }

        if (sizeBytes <= 0) {
            throw new IllegalArgumentException("파일 크기는 0보다 커야 합니다.");
        }

        // 파일 형식에 따른 PDF 페이지 수 정합성 검증
        validatePdfPageCount(fileFormat, pdfPageCount);

        this.contentHash = contentHash;
        this.fileFormat = fileFormat;
        this.sizeBytes = sizeBytes;
        this.pdfPageCount = pdfPageCount;
        this.originalStorageKey = originalStorageKey;
    }

    // PDF는 페이지 수가 1 이상이어야 하며, 다른 형식은 null이어야 한다.
    private static void validatePdfPageCount(FileFormat fileFormat, Integer pdfPageCount) {
        if (fileFormat == FileFormat.PDF) {
            if (pdfPageCount == null || pdfPageCount <= 0) {
                throw new IllegalArgumentException("PDF 페이지 수는 1 이상이어야 합니다.");
            }
        } else if (pdfPageCount != null) {
            throw new IllegalArgumentException("PDF 외의 파일에는 페이지 수를 지정할 수 없습니다.");
        }
    }
}
