package com.parentingbystudy.backend.document;

import com.parentingbystudy.backend.auth.service.SessionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 자료 처리 상태·커리큘럼 조회 통합 테스트 (DOC-API-017)
@SpringBootTest(properties = "app.jwt.secret=doc-api-017-integration-test-secret-32bytes")
@AutoConfigureMockMvc
@Import(DocumentProcessingStatusIntegrationTest.PostgresConfiguration.class)
class DocumentProcessingStatusIntegrationTest {

    // 테스트용 PostgreSQL
    @TestConfiguration(proxyBeanMethods = false)
    static class PostgresConfiguration {
        @Bean
        @ServiceConnection
        PostgreSQLContainer postgresContainer() {
            return new PostgreSQLContainer(DockerImageName.parse("pgvector/pgvector:pg17")
                    .asCompatibleSubstituteFor("postgres"));
        }
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private SessionService sessions;
    @Autowired
    private JdbcTemplate jdbc;

    private long member;
    private long source;
    private long document;

    @BeforeEach
    void setUp() {
        // 테스트마다 새 회원·자료
        member = createMember();
        source = jdbc.queryForObject("""
                INSERT INTO tbl_source (content_hash, file_format, size_bytes)
                VALUES (repeat(md5(?), 2), 'TXT', 100) RETURNING source_id
                """, Long.class, UUID.randomUUID().toString());
        document = jdbc.queryForObject("""
                INSERT INTO tbl_member_material (member_id, source_id, material_name)
                VALUES (?, ?, '과학') RETURNING material_id
                """, Long.class, member, source);
    }

    // 1. QUEUED: 업로드 직후 첫 색인 대기
    @Test
    void queuedRightAfterUpload() throws Exception {
        appliedAttempt("TEXT_EXTRACTION", "COMPLETED", null);
        pendingAttempt("INDEXING");

        mvc.perform(request(document, sessions.issue(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documentId").value(String.valueOf(document)))
                .andExpect(jsonPath("$.status").value("QUEUED"))
                .andExpect(nullField("$.curriculum"))
                .andExpect(nullField("$.failedStep"))
                .andExpect(nullField("$.failureCode"));
    }

    // 2. READY: 소주제를 학습 순서대로 반환
    @Test
    void readyReturnsSubtopicsInLearningOrder() throws Exception {
        appliedAttempt("TEXT_EXTRACTION", "COMPLETED", null);
        appliedAttempt("CONTENT_GENERATION", "COMPLETED", null);
        // 저장 순서와 학습 순서를 일부러 반대로
        long second = addSubtopic("호흡", 2);
        long first = addSubtopic("광합성", 1);

        mvc.perform(request(document, sessions.issue(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.curriculum.subtopics", hasSize(2)))
                .andExpect(jsonPath("$.curriculum.subtopics[0].subtopicId").isString())
                .andExpect(jsonPath("$.curriculum.subtopics[0].subtopicId").value(String.valueOf(first)))
                .andExpect(jsonPath("$.curriculum.subtopics[0].title").value("광합성"))
                .andExpect(jsonPath("$.curriculum.subtopics[0].position").value(1))
                .andExpect(jsonPath("$.curriculum.subtopics[1].subtopicId").value(String.valueOf(second)))
                .andExpect(jsonPath("$.curriculum.subtopics[1].position").value(2))
                .andExpect(nullField("$.failedStep"))
                .andExpect(nullField("$.failureCode"));
    }

    // 3. FAILED: 반영된 실패는 최종 실패
    @Test
    void appliedFailureIsFinalFailure() throws Exception {
        appliedAttempt("TEXT_EXTRACTION", "COMPLETED", null);
        appliedAttempt("CONCEPT_EXTRACTION", "FAILED", "AI_INPUT_UNPROCESSABLE");

        mvc.perform(request(document, sessions.issue(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.failedStep").value("CONCEPT_EXTRACTION"))
                .andExpect(jsonPath("$.failureCode").value("AI_INPUT_UNPROCESSABLE"))
                .andExpect(nullField("$.curriculum"));
    }

    // 4. PROCESSING: 반영 전 실패는 처리 중
    @Test
    void unappliedFailureIsStillProcessing() throws Exception {
        appliedAttempt("TEXT_EXTRACTION", "COMPLETED", null);
        finishedAttempt("CONCEPT_EXTRACTION", "FAILED", "AI_INPUT_UNPROCESSABLE");

        mvc.perform(request(document, sessions.issue(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PROCESSING"))
                .andExpect(nullField("$.curriculum"))
                .andExpect(nullField("$.failedStep"))
                .andExpect(nullField("$.failureCode"))
                .andExpect(nullField("$.recoveryAction"));
    }

    // 5. 시도 0건: 500, 내부 메시지 숨김
    @Test
    void noAttemptIsServerErrorWithoutInternalMessage() throws Exception {
        mvc.perform(request(document, sessions.issue(member)))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.businessCode").value("INTERNAL_SERVER_ERROR"))
                .andExpect(content().string(not(containsString("documentId="))));
    }

    // 6. 다른 회원 자료: 403
    @Test
    void otherMembersDocumentIsForbidden() throws Exception {
        long other = createMember();

        mvc.perform(request(document, sessions.issue(other)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode").value("DOCUMENT_ACCESS_DENIED"));
    }

    // 7. 없는 자료: 404
    @Test
    void unknownDocumentIsNotFound() throws Exception {
        mvc.perform(request(Long.MAX_VALUE, sessions.issue(member)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode").value("DOCUMENT_NOT_FOUND"));
    }

    // 8. 삭제된 자료: 404
    @Test
    void removedDocumentIsNotFound() throws Exception {
        jdbc.update("UPDATE tbl_member_material SET removed_at = now() WHERE material_id = ?", document);

        mvc.perform(request(document, sessions.issue(member)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode").value("DOCUMENT_NOT_FOUND"));
    }

    // 9. 비로그인: 401
    @Test
    void anonymousRequestIsUnauthorized() throws Exception {
        mvc.perform(get("/v1/documents/{documentId}", document))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("AUTHENTICATION_REQUIRED"));
    }

    // 10. 숫자가 아닌 ID: 400
    @Test
    void nonNumericIdIsInvalidInput() throws Exception {
        mvc.perform(request("doc-1", sessions.issue(member)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("documentId"));
    }

    // 11. 파일을 읽을 수 없는 자료: 다른 파일 선택
    @Test
    void unreadableFileRequiresReplacement() throws Exception {
        appliedAttempt("INDEXING", "FAILED", "AI_INPUT_UNPROCESSABLE");

        expectRecoveryAction("REPLACE_FILE");
    }

    // 12. 개념을 찾지 못한 자료: 처음에는 다시 시도, 두 번째부터 다른 파일 선택
    @Test
    void repeatedConceptFailureRequiresReplacement() throws Exception {
        appliedAttempt("CONCEPT_EXTRACTION", 1, "FAILED", "AI_INPUT_UNPROCESSABLE");
        expectRecoveryAction("RETRY");

        appliedAttempt("CONCEPT_EXTRACTION", 2, "FAILED", "AI_INPUT_UNPROCESSABLE");
        expectRecoveryAction("REPLACE_FILE");
    }

    // 13. 다른 원인의 실패는 횟수에서 제외
    @Test
    void otherFailuresAreNotCounted() throws Exception {
        appliedAttempt("CONCEPT_EXTRACTION", 1, "FAILED", "AI_SERVICE_UNAVAILABLE");
        appliedAttempt("CONCEPT_EXTRACTION", 2, "FAILED", "AI_INPUT_UNPROCESSABLE");

        expectRecoveryAction("RETRY");
    }

    private void expectRecoveryAction(String action) throws Exception {
        mvc.perform(request(document, sessions.issue(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.recoveryAction").value(action));
    }

    private MockHttpServletRequestBuilder request(Object documentId, String token) {
        return get("/v1/documents/{documentId}", documentId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    // 키는 있고 값만 null
    private static ResultMatcher nullField(String path) {
        return result -> {
            jsonPath(path).hasJsonPath().match(result);
            jsonPath(path).value(nullValue()).match(result);
        };
    }

    private long createMember() {
        return jdbc.queryForObject("""
                INSERT INTO tbl_member (nickname, terms_agreed_at, privacy_agreed_at, free_hint_next_reset_at)
                VALUES (?, now(), now(), now()) RETURNING member_id
                """, Long.class, UUID.randomUUID().toString().substring(0, 12));
    }

    // 결과 반영까지 끝난 시도
    private void appliedAttempt(String stage, String status, String failureCode) {
        appliedAttempt(stage, 1, status, failureCode);
    }

    private void appliedAttempt(String stage, int attemptNo, String status, String failureCode) {
        jdbc.update("""
                INSERT INTO tbl_source_processing_attempt
                    (source_id, stage_code, attempt_no, status_code, failure_code, finished_at, applied_at)
                VALUES (?, ?, ?, ?, ?, now(), now())
                """, source, stage, attemptNo, status, failureCode);
    }

    // 결과만 받고 반영 전인 시도
    private void finishedAttempt(String stage, String status, String failureCode) {
        jdbc.update("""
                INSERT INTO tbl_source_processing_attempt
                    (source_id, stage_code, attempt_no, status_code, failure_code, finished_at)
                VALUES (?, ?, 1, ?, ?, now())
                """, source, stage, status, failureCode);
    }

    // 대기 시도
    private void pendingAttempt(String stage) {
        jdbc.update("""
                INSERT INTO tbl_source_processing_attempt (source_id, stage_code, attempt_no, status_code)
                VALUES (?, ?, 1, 'PENDING')
                """, source, stage);
    }

    private long addSubtopic(String title, int sortNo) {
        return jdbc.queryForObject("""
                INSERT INTO tbl_subtopic (source_id, subtopic_title, sort_no)
                VALUES (?, ?, ?) RETURNING subtopic_id
                """, Long.class, source, title, sortNo);
    }
}