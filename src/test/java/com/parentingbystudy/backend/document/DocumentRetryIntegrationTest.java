package com.parentingbystudy.backend.document;

import com.parentingbystudy.backend.auth.service.SessionService;
import com.parentingbystudy.backend.document.service.ConceptExtractionRunService;
import com.parentingbystudy.backend.document.service.IndexingRunService;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.integration.ai.client.ConceptExtractionClient;
import com.parentingbystudy.backend.integration.ai.client.DocumentIndexingClient;
import com.parentingbystudy.backend.integration.ai.client.SubtopicContentClient;
import com.parentingbystudy.backend.learning.content.repository.CurriculumRepository;
import com.parentingbystudy.backend.learning.content.service.ContentGenerationRunService;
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
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 자료 처리 재시도 통합 테스트 (DOC-API-003)
@SpringBootTest(properties = "app.jwt.secret=doc-api-003-integration-test-secret-32bytes")
@AutoConfigureMockMvc
@Import(DocumentRetryIntegrationTest.PostgresConfiguration.class)
class DocumentRetryIntegrationTest {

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
    @Autowired
    private ObjectMapper mapper;
    @Autowired
    private IndexingRunService indexingRunService;
    // 가짜 AI 서버 연결
    @Autowired
    private ConceptExtractionRunService conceptExtractionRunService;
    @Autowired
    private ContentGenerationRunService contentGenerationRunService;
    @Autowired
    private CurriculumRepository curriculumRepository;
    @MockitoBean
    private DocumentIndexingClient indexingClient;
    @MockitoBean
    private ConceptExtractionClient conceptExtractionClient;
    @MockitoBean
    private SubtopicContentClient subtopicContentClient;

    private long member;
    private long source;
    private long document;

    @BeforeEach
    void setUp() {
        // 테스트마다 새 회원·자료
        member = createMember();
        source = jdbc.queryForObject("""
                INSERT INTO tbl_source (content_hash, file_format, size_bytes, original_storage_key)
                VALUES (repeat(md5(?), 2), 'TXT', 100, 'science.txt') RETURNING source_id
                """, Long.class, UUID.randomUUID().toString());
        document = createDocument(member);
        attempt("TEXT_EXTRACTION", 1, "COMPLETED", true);
    }

    // 1. 실패한 단계부터 다시 시작 (이전 단계의 이력과 결과 유지)
    @Test
    void retriesFromFailedStep() throws Exception {
        attempt("INDEXING", 1, "COMPLETED", true);
        saveChunk();
        attempt("CONCEPT_EXTRACTION", 1, "FAILED", true);

        mvc.perform(retry(document, newKey()))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.documentId").value(String.valueOf(document)))
                .andExpect(jsonPath("$.status").value("PROCESSING"))
                .andExpect(jsonPath("$.retryFromStep").value("CONCEPT_EXTRACTION"));

        assertThat(attempts()).containsExactly(
                "TEXT_EXTRACTION 1 COMPLETED", "INDEXING 1 COMPLETED",
                "CONCEPT_EXTRACTION 1 FAILED", "CONCEPT_EXTRACTION 2 PENDING");
        assertThat(chunkCount()).isEqualTo(1);
    }

    // 2. 접수 후 상태 조회 시 처리 중
    @Test
    void statusIsProcessingAfterRetry() throws Exception {
        attempt("CONTENT_GENERATION", 1, "FAILED", true);
        mvc.perform(retry(document, newKey())).andExpect(status().isAccepted());

        mvc.perform(get("/v1/documents/{documentId}", document)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sessions.issue(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PROCESSING"));
    }

    // 3. 자동 재시도 3회 소진 후에도 접수
    @Test
    void acceptsAfterAutomaticRetriesAreExhausted() throws Exception {
        for (int attemptNo = 1; attemptNo <= 4; attemptNo++) {
            attempt("CONCEPT_EXTRACTION", attemptNo, "FAILED", true);
        }

        mvc.perform(retry(document, newKey())).andExpect(status().isAccepted());

        assertThat(attempts()).last().isEqualTo("CONCEPT_EXTRACTION 5 PENDING");
    }

    // 4. 같은 요청 재전송 시 처음 응답 반환, 작업은 1건
    @Test
    void sameKeyReturnsFirstResponse() throws Exception {
        attempt("CONCEPT_EXTRACTION", 1, "FAILED", true);
        String key = newKey();

        JsonNode first = body(retry(document, key));
        JsonNode second = body(retry(document, key));

        assertThat(second).isEqualTo(first);
        assertThat(pendingCount()).isEqualTo(1);
    }

    // 5. 접수 후 삭제한 자료도 같은 요청 재전송 시 처음 응답 반환
    @Test
    void sameKeyReturnsFirstResponseAfterRemoval() throws Exception {
        attempt("CONCEPT_EXTRACTION", 1, "FAILED", true);
        String key = newKey();
        JsonNode first = body(retry(document, key));
        jdbc.update("UPDATE tbl_member_material SET removed_at = now() WHERE material_id = ?", document);

        assertThat(body(retry(document, key))).isEqualTo(first);
    }

    // 6. 다른 키로 동시 요청 시 한 건만 접수
    @Test
    void concurrentRequestsRegisterOnlyOnce() throws Exception {
        attempt("CONCEPT_EXTRACTION", 1, "FAILED", true);
        String token = sessions.issue(member);

        assertThat(sendTogether(retry(document, newKey(), token), retry(document, newKey(), token)))
                .containsExactlyInAnyOrder("202", "409 DOCUMENT_NOT_FAILED");
        assertThat(pendingCount()).isEqualTo(1);
    }

    // 7. 같은 원본을 쓰는 두 회원이 동시에 요청 시 한 건만 접수
    @Test
    void concurrentMembersOfSameSourceRegisterOnlyOnce() throws Exception {
        attempt("CONCEPT_EXTRACTION", 1, "FAILED", true);
        long otherMember = createMember();
        long otherDocument = createDocument(otherMember);

        assertThat(sendTogether(retry(document, newKey()),
                retry(otherDocument, newKey(), sessions.issue(otherMember))))
                .containsExactlyInAnyOrder("202", "409 DOCUMENT_NOT_FAILED");
        assertThat(pendingCount()).isEqualTo(1);
    }

    // 8. 접수한 색인 재시도는 다음 확인 때 AI 서버에 요청 (자동 재시도 소진 후에는 대기 없음)
    @Test
    void retriedIndexingIsRequestedToAiServer() throws Exception {
        for (int attemptNo = 1; attemptNo <= 4; attemptNo++) {
            attempt("INDEXING", attemptNo, "FAILED", true);
        }
        mvc.perform(retry(document, newKey())).andExpect(status().isAccepted());

        indexingRunService.runPending();

        verify(indexingClient).requestIndexing(eq(source), anyLong(), eq("science.txt"));
        assertThat(attempts()).last().isEqualTo("INDEXING 5 PROCESSING");
    }

    // 9. 접수한 개념 추출 재시도는 새 작업 번호로 AI 서버에 요청
    @Test
    void retriedConceptExtractionIsRequestedToAiServer() throws Exception {
        attempt("CONCEPT_EXTRACTION", 1, "FAILED", true);
        mvc.perform(retry(document, newKey())).andExpect(status().isAccepted());
        long newAttempt = pendingAttemptId();
        doAnswer(invocation -> {
            assertThat(attempts()).last().isEqualTo("CONCEPT_EXTRACTION 2 PROCESSING");
            return null;
        }).when(conceptExtractionClient).extract(source, newAttempt);

        // 2번째 작업은 등록 10초 뒤 실행
        waitRetryDelay(newAttempt);
        conceptExtractionRunService.runPending();

        // 별도 스레드에서 끝날 때까지 대기
        await().untilAsserted(() ->
                assertThat(attempts()).contains("CONCEPT_EXTRACTION 2 COMPLETED"));
        verify(conceptExtractionClient).extract(source, newAttempt);
    }

    // 10. 접수한 콘텐츠 생성 재시도는 새 작업 번호로 AI 서버에 요청
    @Test
    void retriedContentGenerationIsRequestedToAiServer() throws Exception {
        long subtopic = curriculumRepository.insertSubtopic(source, 1, "세포", List.of("a"));
        attempt("CONTENT_GENERATION", 1, "FAILED", true);
        mvc.perform(retry(document, newKey())).andExpect(status().isAccepted());
        long newAttempt = pendingAttemptId();

        waitRetryDelay(newAttempt);
        contentGenerationRunService.runPending();

        verify(subtopicContentClient).requestGeneration(source, newAttempt, subtopic, List.of("a"));
        assertThat(attempts()).last().isEqualTo("CONTENT_GENERATION 2 PROCESSING");
    }

    // 11. 처리 중인 자료: 409
    @Test
    void processingDocumentIsNotFailed() throws Exception {
        attempt("INDEXING", 1, "PROCESSING", false);

        mvc.perform(retry(document, newKey()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("DOCUMENT_NOT_FAILED"));
    }

    // 12. 결과 반영 전의 실패: 409 (자동 재시도 가능)
    @Test
    void unappliedFailureIsNotFailed() throws Exception {
        attempt("CONCEPT_EXTRACTION", 1, "FAILED", false);

        mvc.perform(retry(document, newKey()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("DOCUMENT_NOT_FAILED"));
        assertThat(pendingCount()).isZero();
    }

    // 13. 완료된 자료: 409
    @Test
    void readyDocumentIsNotFailed() throws Exception {
        attempt("CONTENT_GENERATION", 1, "COMPLETED", true);

        mvc.perform(retry(document, newKey()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("DOCUMENT_NOT_FAILED"));
    }

    // 14. 같은 키로 다른 자료 요청: 409
    @Test
    void sameKeyWithOtherDocumentIsRejected() throws Exception {
        attempt("CONCEPT_EXTRACTION", 1, "FAILED", true);
        String key = newKey();
        mvc.perform(retry(document, key)).andExpect(status().isAccepted());
        long otherSource = jdbc.queryForObject("""
                INSERT INTO tbl_source (content_hash, file_format, size_bytes)
                VALUES (repeat(md5(?), 2), 'TXT', 100) RETURNING source_id
                """, Long.class, UUID.randomUUID().toString());
        long otherDocument = jdbc.queryForObject("""
                INSERT INTO tbl_member_material (member_id, source_id, material_name)
                VALUES (?, ?, '수학') RETURNING material_id
                """, Long.class, member, otherSource);

        mvc.perform(retry(otherDocument, key))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("IDEMPOTENCY_KEY_REUSED"));
    }

    // 15. 요청 키 없음: 400
    @Test
    void missingKeyIsInvalid() throws Exception {
        mvc.perform(post("/v1/documents/{documentId}/retries", document)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sessions.issue(member)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value(IdempotencyKey.HEADER));
    }

    // 16. 다른 회원 자료: 403
    @Test
    void otherMembersDocumentIsForbidden() throws Exception {
        attempt("CONCEPT_EXTRACTION", 1, "FAILED", true);

        mvc.perform(retry(document, newKey(), sessions.issue(createMember())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode").value("DOCUMENT_ACCESS_DENIED"));
        assertThat(pendingCount()).isZero();
    }

    // 17. 없는 자료: 404
    @Test
    void unknownDocumentIsNotFound() throws Exception {
        mvc.perform(retry(Long.MAX_VALUE, newKey()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode").value("DOCUMENT_NOT_FOUND"));
    }

    // 18. 비로그인: 401
    @Test
    void anonymousRequestIsUnauthorized() throws Exception {
        mvc.perform(post("/v1/documents/{documentId}/retries", document)
                        .header(IdempotencyKey.HEADER, newKey()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("AUTHENTICATION_REQUIRED"));
    }

    // 19. 남은 한도가 없으면 거절: 403 (대기 작업도 등록하지 않음)
    @Test
    void retryOverLimitIsRejected() throws Exception {
        attempt("CONCEPT_EXTRACTION", 1, "FAILED", true);
        createOtherDocument("PROCESSING");

        mvc.perform(retry(document, newKey()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode").value("DOCUMENT_LIMIT_EXCEEDED"));
        assertThat(pendingCount()).isZero();
    }

    // 20. 접수한 자료는 바로 한도에 포함 (다른 실패 자료의 재시도 거절)
    @Test
    void acceptedRetryCountsTowardLimit() throws Exception {
        attempt("CONCEPT_EXTRACTION", 1, "FAILED", true);
        long otherDocument = createOtherDocument("FAILED");
        mvc.perform(retry(document, newKey())).andExpect(status().isAccepted());

        mvc.perform(retry(otherDocument, newKey()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode").value("DOCUMENT_LIMIT_EXCEEDED"));
    }

    // 21. 재시도한 자료가 다시 최종 실패하면 한도 반환
    @Test
    void failedRetryReturnsLimit() throws Exception {
        attempt("CONCEPT_EXTRACTION", 1, "FAILED", true);
        long otherDocument = createOtherDocument("FAILED");
        mvc.perform(retry(document, newKey())).andExpect(status().isAccepted());
        jdbc.update("""
                UPDATE tbl_source_processing_attempt
                SET status_code = 'FAILED', finished_at = now(), applied_at = now()
                WHERE source_attempt_id = ?
                """, pendingAttemptId());

        mvc.perform(retry(otherDocument, newKey())).andExpect(status().isAccepted());
    }

    // 22. 접수 후 한도가 가득 차도 같은 요청 재전송 시 처음 응답 반환
    @Test
    void sameKeyReturnsFirstResponseWhenLimitIsFull() throws Exception {
        attempt("CONCEPT_EXTRACTION", 1, "FAILED", true);
        String key = newKey();
        JsonNode first = body(retry(document, key));
        createOtherDocument("PROCESSING");

        assertThat(body(retry(document, key))).isEqualTo(first);
    }

    // 23. 처리 중인 자료는 한도가 가득 차도 409 (상태를 먼저 확인)
    @Test
    void notFailedIsCheckedBeforeLimit() throws Exception {
        attempt("INDEXING", 1, "PROCESSING", false);
        createOtherDocument("PROCESSING");

        mvc.perform(retry(document, newKey()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("DOCUMENT_NOT_FAILED"));
    }

    // 24. 남은 한도가 1개일 때 서로 다른 자료를 동시에 재시도하면 한 건만 접수
    @Test
    void concurrentRetriesOfDifferentDocumentsKeepLimit() throws Exception {
        attempt("CONCEPT_EXTRACTION", 1, "FAILED", true);
        long otherDocument = createOtherDocument("FAILED");
        String token = sessions.issue(member);

        assertThat(sendTogether(retry(document, newKey(), token), retry(otherDocument, newKey(), token)))
                .containsExactlyInAnyOrder("202", "403 DOCUMENT_LIMIT_EXCEEDED");
    }

    // 25. 파일을 읽을 수 없는 자료: 409 (한도가 가득 차도 원인을 먼저 안내)
    @Test
    void unreadableFileIsNotRetried() throws Exception {
        attempt("INDEXING", 1, "FAILED", true);
        failWith("AI_INPUT_UNPROCESSABLE");
        createOtherDocument("PROCESSING");

        mvc.perform(retry(document, newKey()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("DOCUMENT_NOT_FAILED"));
        assertThat(pendingCount()).isZero();
    }

    // 26. 개념을 찾지 못한 자료: 한 번만 재시도 허용
    @Test
    void conceptFailureIsRetriedOnlyOnce() throws Exception {
        attempt("CONCEPT_EXTRACTION", 1, "FAILED", true);
        failWith("AI_INPUT_UNPROCESSABLE");
        mvc.perform(retry(document, newKey())).andExpect(status().isAccepted());
        jdbc.update("""
                UPDATE tbl_source_processing_attempt
                SET status_code = 'FAILED', finished_at = now(), applied_at = now()
                WHERE source_attempt_id = ?
                """, pendingAttemptId());
        failWith("AI_INPUT_UNPROCESSABLE");

        mvc.perform(retry(document, newKey()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("DOCUMENT_NOT_FAILED"));
        assertThat(pendingCount()).isZero();
    }

    // 실패한 작업에 실패 코드 기록
    private void failWith(String failureCode) {
        jdbc.update("UPDATE tbl_source_processing_attempt SET failure_code = ? "
                + "WHERE source_id = ? AND status_code = 'FAILED'", failureCode, source);
    }

    private MockHttpServletRequestBuilder retry(long documentId, String key) {
        return retry(documentId, key, sessions.issue(member));
    }

    private static MockHttpServletRequestBuilder retry(long documentId, String key, String token) {
        return post("/v1/documents/{documentId}/retries", documentId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header(IdempotencyKey.HEADER, key);
    }

    // 두 요청을 동시에 보낸 뒤 상태 코드와 오류 코드 반환
    private List<String> sendTogether(MockHttpServletRequestBuilder first, MockHttpServletRequestBuilder second)
            throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<String> firstResult = executor.submit(() -> send(first, start));
            Future<String> secondResult = executor.submit(() -> send(second, start));
            start.countDown();
            return List.of(firstResult.get(), secondResult.get());
        }
    }

    private String send(MockHttpServletRequestBuilder request, CountDownLatch start) throws Exception {
        start.await();
        MockHttpServletResponse response = mvc.perform(request).andReturn().getResponse();
        if (response.getStatus() == 202) {
            return "202";
        }
        return response.getStatus() + " "
                + mapper.readTree(response.getContentAsString()).get("businessCode").asString();
    }

    // 저장된 응답은 필드 순서가 바뀔 수 있어 JSON으로 비교
    private JsonNode body(MockHttpServletRequestBuilder request) throws Exception {
        return mapper.readTree(mvc.perform(request).andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString());
    }

    private static String newKey() {
        return UUID.randomUUID().toString();
    }

    private long createMember() {
        return jdbc.queryForObject("""
                INSERT INTO tbl_member (nickname, terms_agreed_at, privacy_agreed_at, free_hint_next_reset_at)
                VALUES (?, now(), now(), now()) RETURNING member_id
                """, Long.class, UUID.randomUUID().toString().substring(0, 12));
    }

    // 회원 과목 (모두 같은 원본 사용)
    private long createDocument(long memberId) {
        return jdbc.queryForObject("""
                INSERT INTO tbl_member_material (member_id, source_id, material_name)
                VALUES (?, ?, '과학') RETURNING material_id
                """, Long.class, memberId, source);
    }

    // 같은 회원의 다른 자료 (원본도 다름, status: 색인 상태)
    private long createOtherDocument(String status) {
        long otherSource = jdbc.queryForObject("""
                INSERT INTO tbl_source (content_hash, file_format, size_bytes)
                VALUES (repeat(md5(?), 2), 'TXT', 100) RETURNING source_id
                """, Long.class, UUID.randomUUID().toString());
        boolean failed = status.equals("FAILED");
        jdbc.update("""
                INSERT INTO tbl_source_processing_attempt
                    (source_id, stage_code, attempt_no, status_code, finished_at, applied_at)
                VALUES (?, 'INDEXING', 1, ?, CASE WHEN ? THEN now() END, CASE WHEN ? THEN now() END)
                """, otherSource, status, failed, failed);
        return jdbc.queryForObject("""
                INSERT INTO tbl_member_material (member_id, source_id, material_name)
                VALUES (?, ?, '화학') RETURNING material_id
                """, Long.class, member, otherSource);
    }

    // 색인 결과 (위치 1개, 청크 1개)
    private void saveChunk() {
        jdbc.update("""
                WITH locator AS (
                    INSERT INTO tbl_source_locator (source_id, page_no) VALUES (?, 1) RETURNING locator_id
                )
                INSERT INTO tbl_source_chunk (locator_id, chunk_text) SELECT locator_id, '본문' FROM locator
                """, source);
    }

    private int chunkCount() {
        return jdbc.queryForObject("""
                SELECT count(*) FROM tbl_source_chunk JOIN tbl_source_locator USING (locator_id)
                WHERE source_id = ?
                """, Integer.class, source);
    }

    // 단계별 처리 이력 (applied: 결과 반영 여부)
    private void attempt(String stage, int attemptNo, String status, boolean applied) {
        boolean finished = status.equals("COMPLETED") || status.equals("FAILED");
        jdbc.update("""
                INSERT INTO tbl_source_processing_attempt
                    (source_id, stage_code, attempt_no, status_code, finished_at, applied_at)
                VALUES (?, ?, ?, ?, CASE WHEN ? THEN now() END, CASE WHEN ? THEN now() END)
                """, source, stage, attemptNo, status, finished, applied);
    }

    private List<String> attempts() {
        return jdbc.queryForList("""
                SELECT stage_code || ' ' || attempt_no || ' ' || status_code
                FROM tbl_source_processing_attempt WHERE source_id = ? ORDER BY source_attempt_id
                """, String.class, source);
    }

    private long pendingAttemptId() {
        return jdbc.queryForObject("""
                SELECT source_attempt_id FROM tbl_source_processing_attempt
                WHERE source_id = ? AND status_code = 'PENDING'
                """, Long.class, source);
    }

    // 재시도 대기 시간(10초)이 지난 상태로 변경
    private void waitRetryDelay(long attemptId) {
        jdbc.update("UPDATE tbl_source_processing_attempt SET started_at = started_at - interval '11 seconds' "
                + "WHERE source_attempt_id = ?", attemptId);
    }

    private int pendingCount() {
        return jdbc.queryForObject("""
                SELECT count(*) FROM tbl_source_processing_attempt
                WHERE source_id = ? AND status_code = 'PENDING'
                """, Integer.class, source);
    }
}
