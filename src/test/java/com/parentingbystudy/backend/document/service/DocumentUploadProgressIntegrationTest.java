package com.parentingbystudy.backend.document.service;

import com.parentingbystudy.backend.document.service.DocumentUploadService.RegistrationResult;
import com.parentingbystudy.backend.learning.progress.service.SubjectProgressService;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;

// 과목 추가와 진도 생성이 함께 저장·롤백되는지 확인 (DOC-API-012, DOC-API-013)
@SpringBootTest(properties = "app.jwt.secret=document-upload-progress-test-32bytes")
class DocumentUploadProgressIntegrationTest {

    // 공통 TestcontainersConfiguration은 상위 패키지 전용이라 같은 이미지로 따로 띄운다.
    @TestConfiguration(proxyBeanMethods = false)
    static class Config {
        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer(DockerImageName.parse("pgvector/pgvector:pg17")
                    .asCompatibleSubstituteFor("postgres"));
        }
    }

    // 업로드 파일은 테스트 임시 폴더에 저장한다.
    @TempDir
    static Path uploadDir;

    @DynamicPropertySource
    static void uploadDir(DynamicPropertyRegistry registry) {
        registry.add("app.document.upload-dir", () -> uploadDir.toString());
    }

    @Autowired
    DocumentUploadService service;
    @MockitoSpyBean
    SubjectProgressService progressService;
    @Autowired
    JdbcTemplate jdbc;

    private long memberId;

    @BeforeEach
    void createMember() {
        // 닉네임·이메일은 UNIQUE라 테스트마다 다르게 만든다.
        String unique = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        memberId = jdbc.queryForObject("""
                INSERT INTO tbl_member (email, nickname, terms_agreed_at, privacy_agreed_at, free_hint_next_reset_at)
                VALUES (?, ?, now(), now(), now())
                RETURNING member_id
                """, Long.class, unique + "@example.test", "u" + unique);
    }

    // 10-1. 업로드한 과목마다 진도 1행, 현재 소주제는 비어 있음
    @Test
    void createsProgressWithMaterial() throws IOException {
        RegistrationResult result = service.registerNewPdf(memberId, pdf());

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM tbl_subject_progress WHERE material_id = ? AND current_subtopic_id IS NULL",
                Integer.class, result.documentId()))
                .isEqualTo(1);
    }

    // 10-2. 진도 생성 실패 → 과목·원본·처리 시도·저장 파일까지 모두 되돌림
    @Test
    void rollsBackUploadWhenProgressFails() throws IOException {
        doThrow(new DataIntegrityViolationException("진도 생성 실패"))
                .when(progressService).createProgress(anyLong());
        long sourcesBefore = sourceCount();

        assertThatThrownBy(() -> service.registerNewPdf(memberId, pdf()))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM tbl_member_material WHERE member_id = ?", Integer.class, memberId))
                .isZero();
        assertThat(sourceCount()).isEqualTo(sourcesBefore);
        assertThat(storedPdfCount()).isEqualTo(sourcesBefore);
    }

    // 글자가 있는 1쪽 PDF. 내용이 매번 달라 같은 원본으로 겹치지 않는다.
    private static MockMultipartFile pdf() throws IOException {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                content.newLineAtOffset(72, 720);
                content.showText("cell " + UUID.randomUUID());
                content.endText();
            }
            document.save(out);
            return new MockMultipartFile("file", "biology.pdf", "application/pdf", out.toByteArray());
        }
    }

    private long sourceCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM tbl_source", Long.class);
    }

    private long storedPdfCount() throws IOException {
        try (Stream<Path> files = Files.list(uploadDir)) {
            return files.filter(file -> file.toString().endsWith(".pdf")).count();
        }
    }
}