package com.parentingbystudy.backend.document;

import com.parentingbystudy.backend.auth.service.SessionService;
import com.parentingbystudy.backend.document.cleanup.SourceCleanupRepository.CleanupTarget;
import com.parentingbystudy.backend.document.cleanup.SourceCleanupScheduler;
import com.parentingbystudy.backend.document.cleanup.SourceCleanupService;
import com.parentingbystudy.backend.document.storage.SourceFileStorage;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.integration.ai.client.ConceptGraphClient;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.ObjectMapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 마지막 보유자가 삭제한 원본 정리 (DOC-API-002, DOC-API-012)
@SpringBootTest(properties = "app.jwt.secret=doc-api-002-source-cleanup-secret-32bytes")
@AutoConfigureMockMvc
@Sql("/auth007-data.sql")
class SourceCleanupIntegrationTest {

    private static final long MEMBER = 1L;
    private static final long OTHER_MEMBER = 2L;
    private static final long OTHER_SOURCE = 11L;

    @TempDir
    private static Path uploadDir;

    @Autowired private MockMvc mvc;
    @Autowired private SessionService sessions;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObjectMapper mapper;
    @Autowired private SourceCleanupService cleanupService;
    @Autowired private SourceCleanupScheduler scheduler;
    @MockitoSpyBean private SourceFileStorage sourceFileStorage;
    @MockitoBean private ConceptGraphClient conceptGraphClient;

    private MockMultipartFile file;
    private String token;
    private String otherToken;

    @TestConfiguration(proxyBeanMethods = false)
    static class DatabaseConfiguration {

        // 테스트용 PostgreSQL (pgvector 확장 포함)
        @Bean
        @ServiceConnection
        PostgreSQLContainer postgresContainer() {
            return new PostgreSQLContainer(DockerImageName.parse("pgvector/pgvector:pg17")
                    .asCompatibleSubstituteFor("postgres"));
        }
    }

    // 업로드 파일은 테스트 임시 폴더에 저장
    @DynamicPropertySource
    static void uploadDirectory(DynamicPropertyRegistry registry) {
        registry.add("app.document.upload-dir", () -> uploadDir.toString());
    }

    // 과목이 없는 회원 2명
    @BeforeEach
    void setUp() throws Exception {
        jdbc.update("DELETE FROM tbl_member_material");
        token = sessions.issue(MEMBER);
        otherToken = sessions.issue(OTHER_MEMBER);
        file = pdf();
    }

    @Test
    @DisplayName("마지막 보유자가 삭제하고 7일이 지나면 원본 파일 정리, 학습 자료와 보관 노트 유지")
    void cleanAfterLastOwner() throws Exception {
        long documentId = uploadReady(token);
        Path original = storedFile();
        remove(token, documentId).andExpect(status().isOk());
        assertThat(cleanupStatus()).containsExactly("PENDING");

        // 유예 기간에는 그대로 둔다.
        jdbc.update("UPDATE tbl_source_cleanup SET created_at = now() - INTERVAL '6 days 23 hours'");
        scheduler.runPending();
        assertThat(cleanupStatus()).containsExactly("PENDING");
        assertThat(original).exists();

        passGracePeriod();
        scheduler.runPending();

        assertThat(cleanupStatus()).containsExactly("COMPLETED");
        assertThat(original).doesNotExist();
        assertThat(storageKey()).isNull();
        assertThat(count("SELECT count(*) FROM tbl_source_processing_attempt WHERE source_id = " + sourceId()))
                .isEqualTo(2);
        assertThat(count("SELECT count(*) FROM tbl_archived_note WHERE material_id = " + documentId)).isOne();
    }

    @Test
    @DisplayName("다른 보유자가 있으면 정리하지 않고, 그 회원도 삭제하면 정리 예약")
    void keepWhileOwned() throws Exception {
        long first = uploadReady(token);
        long second = upload(otherToken);

        remove(token, first).andExpect(status().isOk());
        assertThat(cleanupStatus()).isEmpty();

        remove(otherToken, second).andExpect(status().isOk());
        assertThat(cleanupStatus()).containsExactly("PENDING");
    }

    @Test
    @DisplayName("마지막 보유자 2명이 동시에 삭제해도 정리 예약 1건")
    void concurrentLastOwners() throws Exception {
        long first = uploadReady(token);
        long second = upload(otherToken);
        var start = new CountDownLatch(1);

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var one = executor.submit(() -> {
                start.await();
                return remove(token, first).andReturn().getResponse().getStatus();
            });
            var two = executor.submit(() -> {
                start.await();
                return remove(otherToken, second).andReturn().getResponse().getStatus();
            });
            start.countDown();
            assertThat(List.of(one.get(15, TimeUnit.SECONDS), two.get(15, TimeUnit.SECONDS)))
                    .containsExactly(200, 200);
        }
        assertThat(cleanupStatus()).containsExactly("PENDING");
    }

    @Test
    @DisplayName("프리셋 원본은 마지막 회원이 삭제해도 유지")
    void keepPresetSource() throws Exception {
        long documentId = uploadReady(token);
        jdbc.update("INSERT INTO tbl_source_preset (preset_id, source_id, preset_name) VALUES (1, ?, '생물 기초')",
                sourceId());

        remove(token, documentId).andExpect(status().isOk());

        assertThat(cleanupStatus()).isEmpty();
        assertThat(storedFile()).exists();
    }

    @Test
    @DisplayName("정리 전에 다시 올리면 정리 취소, 이미 조회한 작업도 파일을 지우지 않음")
    void cancelByUpload() throws Exception {
        long documentId = uploadReady(token);
        remove(token, documentId).andExpect(status().isOk());
        passGracePeriod();
        CleanupTarget target = cleanupService.findRunnable().getFirst();

        assertThat(upload(token)).isEqualTo(documentId);
        cleanupService.clean(target);

        assertThat(cleanupStatus()).containsExactly("CANCELLED");
        assertThat(storedFile()).exists();
        assertThat(storageKey()).isNotNull();
    }

    @Test
    @DisplayName("취소한 뒤 또 삭제하면 유예 기간을 처음부터 다시 적용")
    void restartGracePeriod() throws Exception {
        long documentId = uploadReady(token);
        remove(token, documentId).andExpect(status().isOk());
        passGracePeriod();
        upload(token);

        remove(token, documentId).andExpect(status().isOk());

        assertThat(cleanupStatus()).containsExactly("PENDING");
        assertThat(cleanupService.findRunnable()).isEmpty();
    }

    @Test
    @DisplayName("정리 후 다시 올리면 새 자료로 등록, 이전 보관 노트 유지")
    void uploadAfterCleanup() throws Exception {
        long documentId = uploadReady(token);
        long oldSource = sourceId();
        remove(token, documentId).andExpect(status().isOk());
        passGracePeriod();
        scheduler.runPending();

        String body = send(token).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("QUEUED"))
                .andExpect(jsonPath("$.restored").value(false))
                .andReturn().getResponse().getContentAsString();

        assertThat(mapper.readTree(body).get("documentId").asLong()).isNotEqualTo(documentId);
        assertThat(sourceId()).isNotEqualTo(oldSource);
        assertThat(storedFile()).hasBinaryContent(file.getBytes());
        assertThat(storageKey()).isNotNull();
        assertThat(count("SELECT count(*) FROM tbl_archived_note WHERE material_id = " + documentId)).isOne();
    }

    @Test
    @DisplayName("정리 중에 들어온 업로드는 정리가 끝난 뒤 새 자료로 등록")
    void uploadWaitingForCleanup() throws Exception {
        long documentId = uploadReady(token);
        remove(token, documentId).andExpect(status().isOk());
        passGracePeriod();
        var deleting = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        doAnswer(invocation -> {
            deleting.countDown();
            if (!release.await(30, TimeUnit.SECONDS)) {
                throw new IllegalStateException("정리 대기 시간 초과");
            }
            return invocation.callRealMethod();
        }).when(sourceFileStorage).delete(any());

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            try {
                var cleanup = executor.submit(() -> scheduler.runPending());
                assertThat(deleting.await(15, TimeUnit.SECONDS)).isTrue();
                var uploaded = executor.submit(() -> upload(token));
                await().atMost(15, TimeUnit.SECONDS).until(() -> isWaitingForSource());

                release.countDown();
                cleanup.get(15, TimeUnit.SECONDS);
                assertThat(uploaded.get(15, TimeUnit.SECONDS)).isNotEqualTo(documentId);
            } finally {
                release.countDown();
            }
        }
        assertThat(cleanupStatus()).containsExactly("COMPLETED");
        assertThat(storedFile()).exists();
        assertThat(storageKey()).isNotNull();
    }

    @Test
    @DisplayName("파일 삭제 실패 시 3번까지 시도 후 실패 기록, 저장 키 유지")
    void recordFailure() throws Exception {
        remove(token, uploadReady(token)).andExpect(status().isOk());
        // 비어 있지 않은 폴더로 바꿔 삭제 실패를 만든다.
        Path target = storedFile();
        Files.delete(target);
        Files.createDirectory(target);
        Files.createFile(target.resolve("keep"));

        passGracePeriod();
        scheduler.runPending();
        assertThat(cleanupStatus()).containsExactly("PENDING");
        scheduler.runPending();
        scheduler.runPending();

        assertThat(cleanupStatus()).containsExactly("FAILED");
        assertThat(count("SELECT retry_count FROM tbl_source_cleanup")).isEqualTo(3);
        assertThat(storageKey()).isNotNull();
    }

    @Test
    @DisplayName("7일이 지나면 본문 조각, 문제은행, 그래프 삭제, 노트와 플래시카드와 다른 자료 유지")
    void deleteContent() throws Exception {
        long documentId = uploadReady(token);
        long source = sourceId();
        saveContent(source);
        saveContent(OTHER_SOURCE);
        remove(token, documentId).andExpect(status().isOk());

        passGracePeriod();
        scheduler.runPending();

        assertThat(contentCounts(source)).containsExactly(0L, 0L);
        assertThat(contentCounts(OTHER_SOURCE)).containsExactly(1L, 1L);
        assertThat(count("SELECT count(*) FROM tbl_note_block_evidence e JOIN tbl_source_locator l "
                + "ON l.locator_id = e.locator_id WHERE l.source_id = " + source)).isOne();
        assertThat(count("SELECT count(*) FROM tbl_flashcard f JOIN tbl_subtopic s "
                + "ON s.subtopic_id = f.subtopic_id WHERE s.source_id = " + source)).isOne();
        verify(conceptGraphClient).deleteConceptGraph(source);
    }

    @Test
    @DisplayName("재업로드로 취소하면 본문 조각, 문제은행, 그래프 유지")
    void keepContentWhenCancelled() throws Exception {
        long documentId = uploadReady(token);
        long source = sourceId();
        saveContent(source);
        remove(token, documentId).andExpect(status().isOk());
        passGracePeriod();
        upload(token);

        scheduler.runPending();

        assertThat(contentCounts(source)).containsExactly(1L, 1L);
        verify(conceptGraphClient, never()).deleteConceptGraph(anyLong());
    }

    @Test
    @DisplayName("그래프 삭제 실패 시 그래프만 다시 삭제")
    void retryGraphOnly() throws Exception {
        long documentId = uploadReady(token);
        long source = sourceId();
        saveContent(source);
        remove(token, documentId).andExpect(status().isOk());
        passGracePeriod();
        doThrow(new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE))
                .when(conceptGraphClient).deleteConceptGraph(source);

        scheduler.runPending();

        assertThat(cleanupStatus()).containsExactly("COMPLETED");
        assertThat(contentCounts(source)).containsExactly(0L, 0L);
        assertThat(graphStatus()).containsExactly("PENDING");

        doNothing().when(conceptGraphClient).deleteConceptGraph(source);
        scheduler.runPending();
        assertThat(graphStatus()).containsExactly("COMPLETED");

        // 파일은 처음 한 번만 삭제
        verify(sourceFileStorage).delete(any());
        verify(conceptGraphClient, times(2)).deleteConceptGraph(source);
    }

    @Test
    @DisplayName("그래프 삭제가 3번 실패하면 중단")
    void stopAfterGraphFailures() throws Exception {
        remove(token, uploadReady(token)).andExpect(status().isOk());
        passGracePeriod();
        doThrow(new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE))
                .when(conceptGraphClient).deleteConceptGraph(anyLong());

        for (int i = 0; i < 4; i++) {
            scheduler.runPending();
        }

        assertThat(graphStatus()).containsExactly("FAILED");
        verify(conceptGraphClient, times(3)).deleteConceptGraph(anyLong());
    }

    @Test
    @DisplayName("그래프가 지워진 뒤 응답을 받지 못해도 다시 올리면 새 자료로 등록, 이후 재시도는 새 자료에 영향 없음")
    void uploadAfterLostGraphResponse() throws Exception {
        long documentId = uploadReady(token);
        long oldSource = sourceId();
        Set<Long> graphs = new HashSet<>(Set.of(oldSource));
        remove(token, documentId).andExpect(status().isOk());
        passGracePeriod();
        // AI 서버는 그래프를 지웠지만 응답이 유실된 상황
        doAnswer(invocation -> {
            graphs.remove(invocation.<Long>getArgument(0));
            throw new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE);
        }).when(conceptGraphClient).deleteConceptGraph(anyLong());
        scheduler.runPending();
        assertThat(graphs).isEmpty();

        send(token).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("QUEUED"))
                .andExpect(jsonPath("$.restored").value(false));
        long newSource = sourceId();
        assertThat(newSource).isNotEqualTo(oldSource);
        graphs.add(newSource);

        doAnswer(invocation -> graphs.remove(invocation.<Long>getArgument(0)))
                .when(conceptGraphClient).deleteConceptGraph(anyLong());
        scheduler.runPending();

        assertThat(graphStatus()).containsExactly("COMPLETED");
        assertThat(graphs).containsExactly(newSource);
        assertThat(storedFile()).hasBinaryContent(file.getBytes());
    }

    @ParameterizedTest(name = "{0}년 {1}월 학습, 현재 {2}년 {3}월 {4} → {5}")
    @DisplayName("올해 배운 자료는 수확제가 끝난 뒤 정리")
    @CsvSource({
            "1, 3, 1, 5, RAISING, PENDING",
            "1, 3, 1, 10, RAISING, PENDING",
            "1, 3, 1, 10, RUNAWAY, PENDING",
            "1, 3, 1, 11, RAISING, COMPLETED",
            "1, 11, 1, 12, RAISING, PENDING",
            "1, 11, 2, 10, RAISING, PENDING",
            "1, 11, 2, 11, RAISING, COMPLETED",
            "1, 3, 1, 5, ENDED, COMPLETED"
    })
    void waitForFestival(int learnedYear, int learnedMonth, int year, int month, String lifecycle, String expected)
            throws Exception {
        long documentId = uploadReady(token);
        long source = sourceId();
        saveContent(source);
        learn(documentId, source, learnedYear, learnedMonth);
        jdbc.update("UPDATE tbl_daughter SET current_game_year = ?, current_game_month = ?, lifecycle_state = ? "
                + "WHERE daughter_id = 11", year, month, lifecycle);
        remove(token, documentId).andExpect(status().isOk());

        passGracePeriod();
        scheduler.runPending();

        assertThat(cleanupStatus()).containsExactly(expected);
    }

    // 딸이 해당 월에 소주제 학습 완료
    private void learn(long documentId, long source, int year, int month) {
        long subtopic = count("SELECT subtopic_id FROM tbl_subtopic WHERE source_id = " + source);
        jdbc.update("INSERT INTO tbl_subject_progress (material_id, current_subtopic_id) VALUES (?, ?) "
                + "ON CONFLICT (material_id) DO NOTHING", documentId, subtopic);
        long progress = count("SELECT progress_id FROM tbl_subject_progress WHERE material_id = " + documentId);
        long plan = count("INSERT INTO tbl_month_plan (daughter_id, game_year, game_month, plan_state) VALUES (11, "
                + year + ", " + month + ", 'COMPLETED') RETURNING month_plan_id");
        jdbc.update("INSERT INTO tbl_action_slot (month_plan_id, slot_no, activity_type, progress_id, subtopic_id, "
                + "status_code) VALUES (?, 1, 'FLASHCARD', ?, ?, 'COMPLETED')", plan, progress, subtopic);
    }

    // 소주제 1개와 본문 조각, 노트, 플래시카드, 문제 1개씩 저장
    private void saveContent(long source) {
        long locator = count("INSERT INTO tbl_source_locator (source_id, page_no) VALUES (" + source
                + ", 1) RETURNING locator_id");
        long subtopic = count("INSERT INTO tbl_subtopic (source_id, subtopic_title, sort_no) VALUES (" + source
                + ", '세포', 9) RETURNING subtopic_id");
        jdbc.update("INSERT INTO tbl_source_chunk (locator_id, chunk_text) VALUES (?, '세포는 생명의 기본 단위다.')", locator);
        jdbc.update("INSERT INTO tbl_subtopic_concept (subtopic_id, concept_key) VALUES (?, '세포')", subtopic);
        long block = count("INSERT INTO tbl_note_block (subtopic_id, block_no, block_type, render_payload) VALUES ("
                + subtopic + ", 1, 'SUMMARY', '{\"content\": \"세포\"}') RETURNING block_id");
        jdbc.update("INSERT INTO tbl_note_block_evidence (block_id, locator_id, evidence_excerpt) VALUES (?, ?, '세포')",
                block, locator);
        jdbc.update("INSERT INTO tbl_flashcard (subtopic_id, term, meaning, locator_id) VALUES (?, '세포', '기본 단위', ?)",
                subtopic, locator);
        long question = count("INSERT INTO tbl_question (subtopic_id, concept_keys, question_kind, prompt, truth_answer, "
                + "hint_block_id) VALUES (" + subtopic + ", '{세포}', 'TIMED_OX', '세포는 기본 단위다.', TRUE, " + block
                + ") RETURNING question_id");
        jdbc.update("INSERT INTO tbl_question_evidence (question_id, locator_id) VALUES (?, ?)", question, locator);
    }

    // 자료의 본문 조각 수, 문제 수
    private List<Long> contentCounts(long source) {
        return List.of(
                count("SELECT count(*) FROM tbl_source_chunk c JOIN tbl_source_locator l "
                        + "ON l.locator_id = c.locator_id WHERE l.source_id = " + source),
                count("SELECT count(*) FROM tbl_question q JOIN tbl_subtopic s "
                        + "ON s.subtopic_id = q.subtopic_id WHERE s.source_id = " + source));
    }

    // 삭제한 지 7일이 지난 상태로 변경
    private void passGracePeriod() {
        jdbc.update("UPDATE tbl_source_cleanup SET created_at = now() - INTERVAL '7 days'");
    }

    // 업로드 후 처리 완료 상태로 변경
    private long uploadReady(String accessToken) throws Exception {
        long documentId = upload(accessToken);
        jdbc.update("""
                UPDATE tbl_source_processing_attempt
                SET stage_code = 'CONTENT_GENERATION', status_code = 'COMPLETED',
                    started_at = now(), finished_at = now(), applied_at = now()
                WHERE stage_code = 'INDEXING' AND source_id = ?
                """, sourceId());
        return documentId;
    }

    private long upload(String accessToken) throws Exception {
        String body = send(accessToken).andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        return mapper.readTree(body).get("documentId").asLong();
    }

    // 학습 자료 업로드 요청
    private ResultActions send(String accessToken) throws Exception {
        return mvc.perform(multipart("/v1/documents").file(file)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                .header("Idempotency-Key", UUID.randomUUID().toString()));
    }

    // 과목 삭제 요청
    private ResultActions remove(String accessToken, long documentId) throws Exception {
        return mvc.perform(delete("/v1/documents/{documentId}", documentId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken));
    }

    // 이 테스트에서 마지막으로 등록된 원본
    private long sourceId() {
        return count("SELECT source_id FROM tbl_source WHERE file_format = 'PDF' ORDER BY source_id DESC LIMIT 1");
    }

    private String storageKey() {
        return jdbc.queryForObject("SELECT original_storage_key FROM tbl_source WHERE file_format = 'PDF' ORDER BY source_id DESC LIMIT 1",
                String.class);
    }

    private Path storedFile() {
        return uploadDir.resolve(jdbc.queryForObject(
                "SELECT content_hash FROM tbl_source WHERE file_format = 'PDF' ORDER BY source_id DESC LIMIT 1", String.class) + ".pdf");
    }

    // 원본 잠금을 기다리는 요청이 있는지 확인
    private boolean isWaitingForSource() {
        return count("SELECT count(*) FROM pg_stat_activity WHERE wait_event_type = 'Lock' "
                + "AND query LIKE '%tbl_source%' AND datname = current_database()") == 1;
    }

    private List<String> cleanupStatus() {
        return jdbc.queryForList("SELECT status_code FROM tbl_source_cleanup WHERE target_type = 'FILE'", String.class);
    }

    private List<String> graphStatus() {
        return jdbc.queryForList("SELECT status_code FROM tbl_source_cleanup WHERE target_type = 'GRAPH'", String.class);
    }

    private long count(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }

    // 매번 내용이 다른 PDF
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
