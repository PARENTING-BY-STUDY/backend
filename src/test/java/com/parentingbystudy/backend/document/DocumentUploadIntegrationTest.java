package com.parentingbystudy.backend.document;

import com.parentingbystudy.backend.auth.service.SessionService;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 학습 자료 업로드 통합 테스트 (DOC-API-012)
@SpringBootTest(properties = "app.jwt.secret=document-upload-integration-test-32bytes")
@AutoConfigureMockMvc
class DocumentUploadIntegrationTest {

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
    MockMvc mvc;
    @Autowired
    SessionService sessions;
    @Autowired
    JdbcTemplate jdbc;

    private long member;

    @BeforeEach
    void setUp() {
        member = createMember();
    }

    // 새 파일 업로드 시 접수하고 색인을 예약한다.
    @Test
    void acceptsNewPdf() throws Exception {
        upload(member, pdf(1)).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.documentId").value(String.valueOf(documentId(member))))
                .andExpect(jsonPath("$.status").value("QUEUED"))
                .andExpect(jsonPath("$.statusUrl").value("/v1/documents/" + documentId(member)))
                .andExpect(jsonPath("$.restored").value(false))
                .andExpect(jsonPath("$.learningCompleted").value(false));

        assertThat(attempts(sourceId(member)))
                .containsExactly("TEXT_EXTRACTION 1 COMPLETED", "INDEXING 1 PENDING");
    }

    // 같은 요청 재전송 시 처음 응답을 반환하고 과목은 늘지 않는다.
    @Test
    void replaysSameRequest() throws Exception {
        String key = UUID.randomUUID().toString();
        MockMultipartFile file = pdf(1);
        upload(member, key, file).andExpect(status().isAccepted());

        upload(member, key, file).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.documentId").value(String.valueOf(documentId(member))))
                .andExpect(jsonPath("$.status").value("QUEUED"));

        assertThat(documentCount(member)).isEqualTo(1);
    }

    // 같은 요청 키로 다른 파일 전송 시 거절한다.
    @Test
    void rejectsReusedKey() throws Exception {
        String key = UUID.randomUUID().toString();
        upload(member, key, pdf(1)).andExpect(status().isAccepted());

        expectError(upload(member, key, pdf(1)), 409, "IDEMPOTENCY_KEY_REUSED");
    }

    // 이미 보유한 파일 업로드 시 과목 수 한도보다 중복을 먼저 안내한다.
    @Test
    void rejectsOwnedFile() throws Exception {
        MockMultipartFile file = pdf(1);
        upload(member, file).andExpect(status().isAccepted());

        expectError(upload(member, file), 409, "DOCUMENT_ALREADY_UPLOADED");
    }

    // 무료 회원은 두 번째 과목 업로드 시 거절한다.
    @Test
    void rejectsOverDocumentLimit() throws Exception {
        upload(member, pdf(1)).andExpect(status().isAccepted());

        expectError(upload(member, pdf(1)), 403, "DOCUMENT_LIMIT_EXCEEDED");
    }

    // 학습을 완료한 과목은 한도에서 제외한다.
    @Test
    void excludesCompletedDocumentFromLimit() throws Exception {
        upload(member, pdf(1)).andExpect(status().isAccepted());
        jdbc.update("UPDATE tbl_subject_progress SET completed_at = now() WHERE material_id = ?", documentId(member));

        upload(member, pdf(1)).andExpect(status().isAccepted());
        expectError(upload(member, pdf(1)), 403, "DOCUMENT_LIMIT_EXCEEDED");
    }

    // 처리에 실패한 과목은 한도에서 제외한다.
    @Test
    void excludesFailedDocumentFromLimit() throws Exception {
        upload(member, pdf(1)).andExpect(status().isAccepted());
        finishIndexing(sourceId(member), "FAILED");

        upload(member, pdf(1)).andExpect(status().isAccepted());
        expectError(upload(member, pdf(1)), 403, "DOCUMENT_LIMIT_EXCEEDED");
    }

    // 재시도 대기 중인 과목은 한도에 포함한다.
    @Test
    void includesRetryingDocumentInLimit() throws Exception {
        upload(member, pdf(1)).andExpect(status().isAccepted());
        long source = sourceId(member);
        finishIndexing(source, "FAILED");
        jdbc.update("""
                INSERT INTO tbl_source_processing_attempt (source_id, stage_code, attempt_no, status_code)
                VALUES (?, 'INDEXING', 2, 'PENDING')
                """, source);

        expectError(upload(member, pdf(1)), 403, "DOCUMENT_LIMIT_EXCEEDED");
    }

    // 남은 한도가 1개일 때 업로드와 재시도 동시 요청 시 한 건만 접수한다.
    @Test
    void acceptsOnlyOneOfUploadAndRetryAtOnce() throws Exception {
        upload(member, pdf(1)).andExpect(status().isAccepted());
        finishIndexing(sourceId(member), "FAILED");
        long failedDocument = documentId(member);
        MockMultipartFile file = pdf(1);
        // 새로 로그인하면 이전 세션이 끝나므로 두 요청에 같은 토큰을 쓴다.
        String token = sessions.issue(member);
        Callable<Integer> upload = () -> sendUpload(token, UUID.randomUUID().toString(), file)
                .andReturn().getResponse().getStatus();
        Callable<Integer> retry = () -> sendRetry(token, failedDocument).andReturn().getResponse().getStatus();

        List<Integer> statuses = new ArrayList<>();
        try (var executor = Executors.newFixedThreadPool(2)) {
            for (var result : executor.invokeAll(List.of(upload, retry))) {
                statuses.add(result.get());
            }
        }

        assertThat(statuses).containsExactlyInAnyOrder(202, 403);
    }

    // 다른 회원이 올린 파일 업로드 시 원본을 재사용하고 색인은 다시 예약하지 않는다.
    @Test
    void reusesSourceOfOtherMember() throws Exception {
        MockMultipartFile file = pdf(1);
        long other = createMember();
        upload(other, file).andExpect(status().isAccepted());

        upload(member, file).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("QUEUED"));

        assertThat(sourceId(member)).isEqualTo(sourceId(other));
        assertThat(documentId(member)).isNotEqualTo(documentId(other));
        assertThat(attempts(sourceId(member))).hasSize(2);
    }

    // 처리가 끝난 원본 재사용 시 바로 READY가 된다.
    @Test
    void returnsReadyForFinishedSource() throws Exception {
        MockMultipartFile file = pdf(1);
        long other = createMember();
        upload(other, file).andExpect(status().isAccepted());
        finishIndexing(sourceId(other), "COMPLETED");
        jdbc.update("""
                INSERT INTO tbl_source_processing_attempt
                    (source_id, stage_code, attempt_no, status_code, finished_at, applied_at)
                VALUES (?, 'CONTENT_GENERATION', 1, 'COMPLETED', now(), now())
                """, sourceId(other));

        upload(member, file).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("READY"));
    }

    // 처리에 실패한 원본 재사용 시 실패한 단계부터 다시 예약한다.
    @Test
    void retriesFailedSource() throws Exception {
        MockMultipartFile file = pdf(1);
        long other = createMember();
        upload(other, file).andExpect(status().isAccepted());
        finishIndexing(sourceId(other), "FAILED");

        upload(member, file).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PROCESSING"));

        assertThat(attempts(sourceId(member))).containsExactly(
                "TEXT_EXTRACTION 1 COMPLETED", "INDEXING 1 FAILED", "INDEXING 2 PENDING");
    }

    // 두 회원이 같은 파일 동시 업로드 시 둘 다 접수하고 원본은 1개만 만든다.
    @Test
    void acceptsSameFileAtOnce() throws Exception {
        MockMultipartFile file = pdf(1);
        long other = createMember();
        Callable<Integer> mine = () -> upload(member, file).andReturn().getResponse().getStatus();
        Callable<Integer> others = () -> upload(other, file).andReturn().getResponse().getStatus();

        try (var executor = Executors.newFixedThreadPool(2)) {
            for (var result : executor.invokeAll(List.of(mine, others))) {
                assertThat(result.get()).isEqualTo(202);
            }
        }

        assertThat(sourceId(member)).isEqualTo(sourceId(other));
        assertThat(attempts(sourceId(member))).hasSize(2);
    }

    // 원본 재사용 시에도 회원의 쪽수 한도를 적용한다.
    @Test
    void checksPageLimitOfReusedSource() throws Exception {
        MockMultipartFile file = pdf(51);
        long paid = createMember();
        jdbc.update("""
                INSERT INTO tbl_subscription_period (member_id, starts_at, ends_at)
                VALUES (?, now() - interval '1 day', now() + interval '1 day')
                """, paid);
        expectError(upload(member, file), 413, "PDF_PAGE_LIMIT_EXCEEDED");
        upload(paid, file).andExpect(status().isAccepted());

        expectError(upload(member, file), 413, "PDF_PAGE_LIMIT_EXCEEDED");
    }

    // 빈 파일, 지원하지 않는 형식, 손상된 PDF, 용량 초과 시 거절한다.
    @Test
    void rejectsInvalidFile() throws Exception {
        expectError(upload(member, new MockMultipartFile("file", "a.pdf", "application/pdf", new byte[0])),
                400, "INVALID_INPUT");
        expectError(upload(member, new MockMultipartFile("file", "a.txt", "text/plain", "글".getBytes())),
                415, "FILE_TYPE_UNSUPPORTED");
        expectError(upload(member, new MockMultipartFile("file", "a.pdf", "application/pdf", "글".getBytes())),
                422, "FILE_INVALID");
        expectError(upload(member, new MockMultipartFile("file", "a.pdf", "application/pdf",
                new byte[10 * 1024 * 1024 + 1])), 413, "FILE_TOO_LARGE");
        assertThat(documentCount(member)).isZero();
    }

    // 읽을 수 없는 PDF는 원인별로 거절하고 원본 파일, DB 데이터, 처리 작업을 남기지 않는다.
    @Test
    void leavesNothingForUnreadablePdf() throws Exception {
        List<Integer> before = savedCounts();

        expectError(upload(member, passwordPdf()), 422, "FILE_PASSWORD_PROTECTED");
        expectError(upload(member, new MockMultipartFile("file", "a.pdf", "application/pdf", "글".getBytes())),
                422, "FILE_INVALID");
        expectError(upload(member, blankPdf()), 422, "FILE_TEXT_UNREADABLE");

        assertThat(savedCounts()).isEqualTo(before);
        assertThat(documentCount(member)).isZero();
        // 거절된 뒤에도 정상 파일은 바로 올릴 수 있다.
        upload(member, pdf(1)).andExpect(status().isAccepted());
    }

    // 유료 회원도 용량과 쪽수 한도 초과 시 거절한다.
    @Test
    void rejectsPaidMemberOverFileLimit() throws Exception {
        long paid = createMember();
        jdbc.update("""
                INSERT INTO tbl_subscription_period (member_id, starts_at, ends_at)
                VALUES (?, now() - interval '1 day', now() + interval '1 day')
                """, paid);

        expectError(upload(paid, new MockMultipartFile("file", "a.pdf", "application/pdf",
                new byte[50 * 1024 * 1024 + 1])), 413, "FILE_TOO_LARGE");
        expectError(upload(paid, pdf(501)), 413, "PDF_PAGE_LIMIT_EXCEEDED");
        assertThat(documentCount(paid)).isZero();
    }

    // 파일 누락, 파일 2개, 요청 키 누락, 미로그인 시 거절한다.
    @Test
    void rejectsInvalidRequest() throws Exception {
        String token = "Bearer " + sessions.issue(member);
        String key = UUID.randomUUID().toString();

        expectError(mvc.perform(multipart("/v1/documents")
                .header(HttpHeaders.AUTHORIZATION, token).header("Idempotency-Key", key)), 400, "INVALID_INPUT");
        expectError(mvc.perform(multipart("/v1/documents").file(pdf(1)).file(pdf(1))
                .header(HttpHeaders.AUTHORIZATION, token).header("Idempotency-Key", key)), 400, "INVALID_INPUT");
        expectError(mvc.perform(multipart("/v1/documents").file(pdf(1))
                .header(HttpHeaders.AUTHORIZATION, token)), 400, "INVALID_INPUT");
        expectError(mvc.perform(multipart("/v1/documents").file(pdf(1))
                .header("Idempotency-Key", key)), 401, "AUTHENTICATION_REQUIRED");
    }

    private ResultActions upload(long memberId, MockMultipartFile file) throws Exception {
        return upload(memberId, UUID.randomUUID().toString(), file);
    }

    private ResultActions upload(long memberId, String key, MockMultipartFile file) throws Exception {
        return sendUpload(sessions.issue(memberId), key, file);
    }

    private ResultActions sendUpload(String token, String key, MockMultipartFile file) throws Exception {
        MockMultipartHttpServletRequestBuilder request = multipart("/v1/documents").file(file);
        request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        request.header("Idempotency-Key", key);
        return mvc.perform(request);
    }

    private ResultActions sendRetry(String token, long documentId) throws Exception {
        return mvc.perform(post("/v1/documents/{documentId}/retries", documentId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header("Idempotency-Key", UUID.randomUUID().toString()));
    }

    private static void expectError(ResultActions result, int statusCode, String businessCode) throws Exception {
        result.andExpect(status().is(statusCode))
                .andExpect(jsonPath("$.businessCode").value(businessCode));
    }

    // 매번 내용이 다른 PDF를 만들어 테스트끼리 원본이 겹치지 않게 한다.
    private static MockMultipartFile pdf(int pages) throws IOException {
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
            for (int count = 1; count < pages; count++) {
                document.addPage(new PDPage());
            }
            document.save(out);
            return new MockMultipartFile("file", "biology.pdf", "application/pdf", out.toByteArray());
        }
    }

    // 열람 암호가 있는 PDF
    private static MockMultipartFile passwordPdf() throws IOException {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            document.addPage(new PDPage());
            document.protect(new StandardProtectionPolicy("owner", "user", new AccessPermission()));
            document.save(out);
            return new MockMultipartFile("file", "password.pdf", "application/pdf", out.toByteArray());
        }
    }

    // 텍스트가 없는 PDF
    private static MockMultipartFile blankPdf() throws IOException {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            document.addPage(new PDPage());
            document.save(out);
            return new MockMultipartFile("file", "blank.pdf", "application/pdf", out.toByteArray());
        }
    }

    // 원본, 과목, 처리 작업, 저장 파일 수
    private List<Integer> savedCounts() throws IOException {
        List<Integer> counts = new ArrayList<>();
        for (String table : List.of("tbl_source", "tbl_member_material", "tbl_source_processing_attempt")) {
            counts.add(jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class));
        }
        try (Stream<Path> files = Files.walk(uploadDir)) {
            counts.add((int) files.filter(path -> Files.isRegularFile(path)).count());
        }
        return counts;
    }

    private long createMember() {
        return jdbc.queryForObject("""
                INSERT INTO tbl_member (nickname, terms_agreed_at, privacy_agreed_at, free_hint_next_reset_at)
                VALUES (?, now(), now(), now()) RETURNING member_id
                """, Long.class, UUID.randomUUID().toString().substring(0, 12));
    }

    private void finishIndexing(long sourceId, String statusCode) {
        jdbc.update("""
                UPDATE tbl_source_processing_attempt
                SET status_code = ?, finished_at = now(), applied_at = now(),
                    failure_code = CASE WHEN ? = 'FAILED' THEN 'AI_SERVICE_UNAVAILABLE' END,
                    failure_reason = CASE WHEN ? = 'FAILED' THEN '테스트 실패' END
                WHERE source_id = ? AND stage_code = 'INDEXING'
                """, statusCode, statusCode, statusCode, sourceId);
    }

    private long documentId(long memberId) {
        return jdbc.queryForObject("SELECT material_id FROM tbl_member_material WHERE member_id = ?",
                Long.class, memberId);
    }

    private long sourceId(long memberId) {
        return jdbc.queryForObject("SELECT source_id FROM tbl_member_material WHERE member_id = ?",
                Long.class, memberId);
    }

    private int documentCount(long memberId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM tbl_member_material WHERE member_id = ?",
                Integer.class, memberId);
    }

    private List<String> attempts(long sourceId) {
        return jdbc.queryForList("""
                SELECT stage_code || ' ' || attempt_no || ' ' || status_code
                FROM tbl_source_processing_attempt WHERE source_id = ? ORDER BY source_attempt_id
                """, String.class, sourceId);
    }
}