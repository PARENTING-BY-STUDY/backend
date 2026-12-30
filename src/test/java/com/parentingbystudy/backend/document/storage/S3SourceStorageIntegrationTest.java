package com.parentingbystudy.backend.document.storage;

import com.parentingbystudy.backend.auth.service.SessionService;
import com.parentingbystudy.backend.document.entity.FileFormat;
import com.parentingbystudy.backend.document.entity.Source;
import com.parentingbystudy.backend.document.entity.SourceProcessingAttempt;
import com.parentingbystudy.backend.document.entity.SourceProcessingStage;
import com.parentingbystudy.backend.document.repository.SourceProcessingAttemptRepository;
import com.parentingbystudy.backend.document.repository.SourceRepository;
import com.parentingbystudy.backend.document.service.IndexingRunService;
import com.parentingbystudy.backend.integration.ai.client.DocumentIndexingClient;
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
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.awscore.exception.AwsServiceException;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectResponse;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 원본 PDF S3 보관 통합 테스트 (DOC-API-012)
@SpringBootTest(properties = {
        "app.jwt.secret=s3-source-storage-integration-test-32bytes",
        "app.document.s3-bucket=test-bucket"
})
@AutoConfigureMockMvc
class S3SourceStorageIntegrationTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class Config {
        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer(DockerImageName.parse("pgvector/pgvector:pg17")
                    .asCompatibleSubstituteFor("postgres"));
        }
    }

    @TempDir
    static Path uploadDir;

    @DynamicPropertySource
    static void uploadDir(DynamicPropertyRegistry registry) {
        registry.add("app.document.upload-dir", () -> uploadDir.toString());
    }

    @Autowired
    MockMvc mvc;
    @Autowired
    SessionService sessions;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    IndexingRunService indexing;
    @Autowired
    SourceRepository sources;
    @Autowired
    SourceProcessingAttemptRepository attempts;
    @MockitoBean
    S3Client s3Client;
    @MockitoBean
    DocumentIndexingClient indexingClient;

    // S3 대신 쓰는 메모리 저장소
    private final Map<String, byte[]> bucket = new ConcurrentHashMap<>();

    @BeforeEach
    void setUp() throws IOException {
        jdbc.update("DELETE FROM tbl_source_processing_attempt");
        try (Stream<Path> files = Files.list(uploadDir)) {
            for (Path file : files.toList()) {
                Files.delete(file);
            }
        }

        when(s3Client.putObject(anyPutRequest(), any(RequestBody.class))).thenAnswer(invocation -> {
            PutObjectRequest request = PutObjectRequest.builder()
                    .applyMutation(invocation.getArgument(0)).build();
            RequestBody body = invocation.getArgument(1);
            bucket.put(request.bucket() + "/" + request.key(),
                    body.contentStreamProvider().newStream().readAllBytes());
            return PutObjectResponse.builder().build();
        });
        when(s3Client.getObject(anyGetRequest())).thenAnswer(invocation -> {
            GetObjectRequest request = GetObjectRequest.builder()
                    .applyMutation(invocation.getArgument(0)).build();
            byte[] content = bucket.get(request.bucket() + "/" + request.key());
            if (content == null) {
                throw NoSuchKeyException.builder().message("없는 키").build();
            }
            return new ResponseInputStream<>(GetObjectResponse.builder().build(), new ByteArrayInputStream(content));
        });
        doAnswer(invocation -> {
            DeleteObjectRequest request = DeleteObjectRequest.builder()
                    .applyMutation(invocation.getArgument(0)).build();
            bucket.remove(request.bucket() + "/" + request.key());
            return null;
        }).when(s3Client).deleteObject(anyDeleteRequest());
    }

    // 업로드 시 폴더와 S3에 저장
    @Test
    void storesUploadedPdfInS3() throws Exception {
        MockMultipartFile file = pdf();

        upload(createMember(), file).andExpect(status().isAccepted());

        String storageKey = hash(file) + ".pdf";
        assertThat(uploadDir.resolve(storageKey)).hasBinaryContent(file.getBytes());
        assertThat(bucket).containsOnlyKeys("test-bucket/uploads/" + storageKey);
        assertThat(bucket.get("test-bucket/uploads/" + storageKey)).isEqualTo(file.getBytes());
    }

    // S3 저장 실패 시 업로드 취소
    @Test
    void cancelsUploadWhenS3Fails() throws Exception {
        MockMultipartFile file = pdf();
        doThrow(SdkClientException.create("연결 실패"))
                .when(s3Client).putObject(anyPutRequest(), any(RequestBody.class));

        upload(createMember(), file).andExpect(status().isInternalServerError());

        assertThat(sources.findByContentHash(hash(file))).isEmpty();
        assertThat(uploadDir).isEmptyDirectory();
    }

    // 업로드 취소 시 S3 파일 삭제
    @Test
    void deletesS3FileWhenUploadIsRolledBack() throws Exception {
        MockMultipartFile file = pdf();
        jdbc.execute("ALTER TABLE tbl_source_processing_attempt ADD CONSTRAINT ck_test_reject CHECK (false) NOT VALID");
        try {
            upload(createMember(), file).andExpect(result ->
                    assertThat(result.getResponse().getStatus()).isGreaterThanOrEqualTo(400));
        } finally {
            jdbc.execute("ALTER TABLE tbl_source_processing_attempt DROP CONSTRAINT ck_test_reject");
        }

        assertThat(sources.findByContentHash(hash(file))).isEmpty();
        assertThat(uploadDir).isEmptyDirectory();
        assertThat(bucket).isEmpty();
    }

    // 색인 요청 전 S3에서 복원
    @Test
    void restoresMissingPdfBeforeIndexing() {
        String storageKey = pendingIndexing();
        byte[] content = "원본".getBytes();
        bucket.put("test-bucket/uploads/" + storageKey, content);
        doAnswer(invocation -> {
            assertThat(uploadDir.resolve(storageKey)).hasBinaryContent(content);
            return null;
        }).when(indexingClient).requestIndexing(anyLong(), anyLong(), anyString());

        indexing.runPending();

        assertThat(statuses()).containsExactly("PROCESSING");
        assertThat(uploadDir.toFile().list()).containsExactly(storageKey);
    }

    // 폴더에 있는 PDF 사용
    @Test
    void usesExistingPdf() throws Exception {
        String storageKey = pendingIndexing();
        Files.writeString(uploadDir.resolve(storageKey), "원본");

        indexing.runPending();

        verify(s3Client, never()).getObject(anyGetRequest());
        assertThat(statuses()).containsExactly("PROCESSING");
    }

    // S3에도 없을 시 최종 실패
    @Test
    void failsWhenPdfIsNotInS3() {
        pendingIndexing();

        indexing.runPending();

        assertThat(statuses()).containsExactly("FAILED");
        assertThat(failureCode()).isEqualTo("DOCUMENT_NOT_FOUND");
        assertThat(uploadDir).isEmptyDirectory();
        verifyNoInteractions(indexingClient);
    }

    // S3 장애 시 재시도
    @Test
    void retriesWhenS3IsUnavailable() {
        pendingIndexing();
        doThrow(AwsServiceException.builder().message("S3 장애").statusCode(503).build())
                .when(s3Client).getObject(anyGetRequest());

        indexing.runPending();

        assertThat(statuses()).containsExactly("FAILED", "PENDING");
        assertThat(failureCode()).isEqualTo("AI_SERVICE_UNAVAILABLE");
        verifyNoInteractions(indexingClient);
    }

    // 로컬은 S3 미사용
    @Test
    void skipsS3WithoutBucket() {
        S3Client unused = mock(S3Client.class);
        S3SourceStorage storage = new S3SourceStorage(unused, "");

        storage.upload("test.pdf", uploadDir.resolve("test.pdf"));
        storage.delete("test.pdf");

        assertThat(storage.isEnabled()).isFalse();
        verifyNoInteractions(unused);
    }

    private static Consumer<PutObjectRequest.Builder> anyPutRequest() {
        return any();
    }

    private static Consumer<GetObjectRequest.Builder> anyGetRequest() {
        return any();
    }

    private static Consumer<DeleteObjectRequest.Builder> anyDeleteRequest() {
        return any();
    }

    // 파일이 없는 색인 대기 작업 생성
    private String pendingIndexing() {
        String hash = UUID.randomUUID().toString().replace("-", "").repeat(2);
        Source source = sources.save(new Source(hash, FileFormat.PDF, 100, 1, hash + ".pdf"));
        attempts.save(SourceProcessingAttempt.pending(source, SourceProcessingStage.INDEXING, 1, Instant.now()));
        return hash + ".pdf";
    }

    private List<String> statuses() {
        return jdbc.queryForList(
                "SELECT status_code FROM tbl_source_processing_attempt ORDER BY attempt_no", String.class);
    }

    private String failureCode() {
        return jdbc.queryForObject(
                "SELECT failure_code FROM tbl_source_processing_attempt WHERE attempt_no = 1", String.class);
    }

    private ResultActions upload(long memberId, MockMultipartFile file) throws Exception {
        return mvc.perform(multipart("/v1/documents").file(file)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + sessions.issue(memberId))
                .header("Idempotency-Key", UUID.randomUUID().toString()));
    }

    private long createMember() {
        return jdbc.queryForObject("""
                INSERT INTO tbl_member (nickname, terms_agreed_at, privacy_agreed_at, free_hint_next_reset_at)
                VALUES (?, now(), now(), now()) RETURNING member_id
                """, Long.class, UUID.randomUUID().toString().substring(0, 12));
    }

    private static String hash(MockMultipartFile file) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(file.getBytes()));
    }

    // 매번 내용이 다른 PDF 생성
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
}
