package com.parentingbystudy.backend.document;

import com.parentingbystudy.backend.auth.service.SessionService;
import com.parentingbystudy.backend.global.idempotency.IdempotencyRepository;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.ObjectMapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 과목 삭제와 복원 (DOC-API-002, DOC-API-011, DOC-API-012)
@SpringBootTest(properties = "app.jwt.secret=doc-api-002-document-delete-secret-32bytes")
@AutoConfigureMockMvc
@Sql("/auth007-data.sql")
class DocumentDeleteIntegrationTest {

    // 삭제할 과목 (회원 1의 자료 1), 한도 초과로 잠긴 과목 (자료 2)
    private static final long MEMBER = 1L;
    private static final long OTHER_MEMBER = 2L;
    private static final long DOCUMENT = 11L;
    private static final long LOCKED_DOCUMENT = 12L;

    @TempDir
    private static Path uploadDir;

    @Autowired private MockMvc mvc;
    @Autowired private SessionService sessions;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObjectMapper mapper;
    @MockitoSpyBean private IdempotencyRepository idempotencyRepository;

    private String token;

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

    // 무료 회원, 학습 가능한 과목, 첫 장까지 배운 상태로 준비
    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM tbl_subscription_period");
        jdbc.update("DELETE FROM tbl_archived_note");
        jdbc.update("""
                INSERT INTO tbl_source_processing_attempt
                    (source_id, stage_code, attempt_no, status_code, started_at, finished_at, applied_at)
                SELECT source_id, 'CONTENT_GENERATION', 1, 'COMPLETED', now(), now(), now()
                FROM tbl_source
                """);
        jdbc.update("""
                INSERT INTO tbl_subject_progress (progress_id, material_id, current_subtopic_id)
                VALUES (11, 11, 11)
                """);
        jdbc.update("INSERT INTO tbl_chapter_unlock (progress_id, subtopic_id) VALUES (11, 11)");
        token = sessions.issue(MEMBER);
    }

    @Test
    @DisplayName("삭제 성공 시 정리 노트 보관, 잠긴 과목 해제, 학습 기록 유지")
    void deleteDocument() throws Exception {
        String body = remove(DOCUMENT).andExpect(status().isOk())
                .andExpect(jsonPath("$.documentId").value("11"))
                .andReturn().getResponse().getContentAsString();
        long archivedNoteId = mapper.readTree(body).get("archivedNoteId").asLong();

        assertThat(isRemoved(DOCUMENT)).isTrue();
        assertThat(count("SELECT count(*) FROM tbl_archived_note WHERE material_id = 11 "
                + "AND archive_reason = 'SUBJECT_DELETED' AND archived_note_id = " + archivedNoteId)).isOne();
        assertThat(count("SELECT count(*) FROM tbl_archived_note_chapter WHERE subtopic_id = 11 "
                + "AND archived_note_id = " + archivedNoteId)).isOne();
        assertThat(isLocked(LOCKED_DOCUMENT)).isFalse();
        assertThat(count("SELECT count(*) FROM tbl_chapter_unlock WHERE progress_id = 11")).isOne();
    }

    @Test
    @DisplayName("같은 키 재전송 시 처음 응답 반환, 키 없이 다시 삭제 시 404")
    void replay() throws Exception {
        String key = UUID.randomUUID().toString();
        String first = remove(DOCUMENT, key).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String second = remove(DOCUMENT, key).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(mapper.readTree(second)).isEqualTo(mapper.readTree(first));
        assertThat(archivedNoteCount(DOCUMENT)).isOne();
        expectError(remove(DOCUMENT), 404, "DOCUMENT_NOT_FOUND");
    }

    @Test
    @DisplayName("로그인하지 않으면 401, 다른 회원의 과목은 403, 없는 과목은 404")
    void rejectsInaccessibleDocument() throws Exception {
        mvc.perform(delete("/v1/documents/{documentId}", DOCUMENT)).andExpect(status().isUnauthorized());
        expectError(remove(999), 404, "DOCUMENT_NOT_FOUND");
        token = sessions.issue(OTHER_MEMBER);
        expectError(remove(DOCUMENT), 403, "DOCUMENT_ACCESS_DENIED");

        expectUnchanged();
    }

    @Test
    @DisplayName("자료 처리 중인 과목은 409")
    void rejectsProcessingDocument() throws Exception {
        jdbc.update("""
                UPDATE tbl_source_processing_attempt
                SET status_code = 'PROCESSING', finished_at = NULL, applied_at = NULL
                WHERE source_id = 11
                """);

        expectError(remove(DOCUMENT), 409, "DOCUMENT_PROCESSING");
        expectUnchanged();
    }

    @Test
    @DisplayName("이번 달 학습이 진행 중인 과목은 409")
    void rejectsDocumentInUse() throws Exception {
        startActivity("IN_PROGRESS");

        expectError(remove(DOCUMENT), 409, "SLOT_STATE_INVALID")
                .andExpect(jsonPath("$.message").value("학습이 진행 중인 과목은 삭제할 수 없습니다."));
        expectUnchanged();
    }

    @Test
    @DisplayName("가출 중에는 진행 중이던 행동이 남아 있어도 삭제 가능")
    void deleteDuringRunaway() throws Exception {
        startActivity("SKIPPED");
        jdbc.update("UPDATE tbl_daughter SET lifecycle_state = 'RUNAWAY' WHERE daughter_id = 11");

        remove(DOCUMENT).andExpect(status().isOk());
        assertThat(isRemoved(DOCUMENT)).isTrue();
    }

    @Test
    @DisplayName("복귀 후에는 지난달에 멈춘 행동이 남아 있어도 삭제 가능")
    void deleteAfterReturn() throws Exception {
        startActivity("SKIPPED");
        jdbc.update("UPDATE tbl_daughter SET current_game_month = 2 WHERE daughter_id = 11");

        remove(DOCUMENT).andExpect(status().isOk());
        assertThat(isRemoved(DOCUMENT)).isTrue();
    }

    @Test
    @DisplayName("동시 삭제 시 한 번만 처리")
    void concurrent() throws Exception {
        var start = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = executor.submit(() -> {
                start.await();
                return remove(DOCUMENT).andReturn().getResponse().getStatus();
            });
            var second = executor.submit(() -> {
                start.await();
                return remove(DOCUMENT).andReturn().getResponse().getStatus();
            });
            start.countDown();
            assertThat(new Integer[]{first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS)})
                    .containsExactlyInAnyOrder(200, 404);
        }
        assertThat(archivedNoteCount(DOCUMENT)).isOne();
    }

    @Test
    @DisplayName("처리 중 오류 시 모두 취소, 같은 키로 다시 삭제 가능")
    void rollback() throws Exception {
        String key = UUID.randomUUID().toString();
        // 삭제 처리가 끝난 뒤, 응답 저장에서 첫 요청만 실패
        doThrow(new IllegalStateException("응답 저장 실패")).doCallRealMethod()
                .when(idempotencyRepository).save(anyLong(), any(), any());

        remove(DOCUMENT, key).andExpect(status().isInternalServerError());
        expectUnchanged();

        remove(DOCUMENT, key).andExpect(status().isOk());
        assertThat(isRemoved(DOCUMENT)).isTrue();
    }

    @Test
    @DisplayName("삭제 후 같은 파일 업로드 시 기존 과목 복원, 보관 노트 목록에서 제거")
    void restoreByUpload() throws Exception {
        MockMultipartFile file = pdf();
        long documentId = uploadReadyDocument(file);
        remove(documentId).andExpect(status().isOk());
        assertThat(archivedNoteCount(documentId)).isOne();

        upload(file).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.documentId").value(String.valueOf(documentId)))
                .andExpect(jsonPath("$.restored").value(true))
                .andExpect(jsonPath("$.learningCompleted").value(false));

        assertThat(isRemoved(documentId)).isFalse();
        assertThat(archivedNoteCount(documentId)).isZero();
        assertThat(count("SELECT count(*) FROM tbl_subject_progress WHERE material_id = " + documentId)).isOne();
        expectError(upload(file), 409, "DOCUMENT_ALREADY_UPLOADED");
    }

    @Test
    @DisplayName("한도가 찼으면 복원하지 않고 403, 보관 노트 유지")
    void rejectsRestoreOverLimit() throws Exception {
        MockMultipartFile file = pdf();
        long documentId = uploadReadyDocument(file);
        remove(documentId).andExpect(status().isOk());
        upload(pdf()).andExpect(status().isAccepted()).andExpect(jsonPath("$.restored").value(false));

        expectError(upload(file), 403, "DOCUMENT_LIMIT_EXCEEDED");
        assertThat(isRemoved(documentId)).isTrue();
        assertThat(archivedNoteCount(documentId)).isOne();
    }

    @Test
    @DisplayName("삭제 후 같은 프리셋 선택 시 기존 과목 복원, 프리셋 연결 유지")
    void restoreByPreset() throws Exception {
        jdbc.update("DELETE FROM tbl_member_material WHERE material_id = 12");
        addPreset();
        remove(DOCUMENT).andExpect(status().isOk());

        selectPreset().andExpect(status().isCreated()).andExpect(jsonPath("$.documentId").value("11"));

        assertThat(isRemoved(DOCUMENT)).isFalse();
        assertThat(archivedNoteCount(DOCUMENT)).isZero();
        assertThat(count("SELECT count(*) FROM tbl_member_material_preset WHERE material_id = 11")).isOne();
        assertThat(count("SELECT count(*) FROM tbl_chapter_unlock WHERE progress_id = 11")).isOne();
        expectError(selectPreset(), 409, "PRESET_ALREADY_SELECTED");
    }

    @Test
    @DisplayName("한도가 차도 학습 완료 과목은 업로드로 복원, 완료 상태와 진도 유지")
    void restoreCompletedByUpload() throws Exception {
        MockMultipartFile file = pdf();
        long documentId = uploadReadyDocument(file);
        completeLearning(documentId);
        String progress = progressOf(documentId);
        remove(documentId).andExpect(status().isOk());
        upload(pdf()).andExpect(status().isAccepted());

        upload(file).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.documentId").value(String.valueOf(documentId)))
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.restored").value(true))
                .andExpect(jsonPath("$.learningCompleted").value(true));

        assertThat(isRemoved(documentId)).isFalse();
        assertThat(archivedNoteCount(documentId)).isZero();
        assertThat(progressOf(documentId)).isEqualTo(progress);
        // 완료 과목 복원 후에도 새 과목은 한도 적용
        expectError(upload(pdf()), 403, "DOCUMENT_LIMIT_EXCEEDED");
    }

    @Test
    @DisplayName("한도가 차도 학습 완료 프리셋은 복원, 학습 중이던 프리셋은 403")
    void restoreCompletedByPreset() throws Exception {
        // 남은 자료 2로 무료 한도 1개가 찬 상태
        addPreset();
        remove(DOCUMENT).andExpect(status().isOk());

        expectError(selectPreset(), 403, "DOCUMENT_LIMIT_EXCEEDED");
        assertThat(isRemoved(DOCUMENT)).isTrue();
        assertThat(archivedNoteCount(DOCUMENT)).isOne();

        completeLearning(DOCUMENT);
        String progress = progressOf(DOCUMENT);
        selectPreset().andExpect(status().isCreated())
                .andExpect(jsonPath("$.documentId").value("11"))
                .andExpect(jsonPath("$.status").value("READY"));
        assertThat(isRemoved(DOCUMENT)).isFalse();
        assertThat(archivedNoteCount(DOCUMENT)).isZero();
        assertThat(progressOf(DOCUMENT)).isEqualTo(progress);
    }

    @Test
    @DisplayName("삭제 처리 중 들어온 재시도는 삭제 완료 후 404, 작업 미등록")
    void retryWaitingForDeletion() throws Exception {
        failDocument();

        List<String> results = sendInOrder(key -> remove(DOCUMENT, key), key -> retry(DOCUMENT, key));

        assertThat(results).containsExactly("200", "404 DOCUMENT_NOT_FOUND");
        assertThat(isRemoved(DOCUMENT)).isTrue();
        assertThat(archivedNoteCount(DOCUMENT)).isOne();
        assertThat(attempts(DOCUMENT)).containsExactly("CONTENT_GENERATION 1 FAILED");
    }

    @Test
    @DisplayName("재시도 접수 중 들어온 삭제는 접수 완료 후 409, 과목 유지")
    void deletionWaitingForRetry() throws Exception {
        failDocument();

        List<String> results = sendInOrder(key -> retry(DOCUMENT, key), key -> remove(DOCUMENT, key));

        assertThat(results).containsExactly("202", "409 DOCUMENT_PROCESSING");
        assertThat(isRemoved(DOCUMENT)).isFalse();
        assertThat(archivedNoteCount(DOCUMENT)).isZero();
        assertThat(attempts(DOCUMENT))
                .containsExactly("CONTENT_GENERATION 1 FAILED", "CONTENT_GENERATION 2 PENDING");
    }

    // 요청 키를 받아 보내는 요청
    private interface KeyRequest {
        ResultActions send(String key) throws Exception;
    }

    // 첫 요청이 커밋 직전에 멈춘 동안 두 번째 요청이 회원 잠금을 기다리게 한 뒤, 두 응답을 순서대로 반환
    private List<String> sendInOrder(KeyRequest first, KeyRequest second) throws Exception {
        String firstKey = UUID.randomUUID().toString();
        var beforeCommit = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        doAnswer(invocation -> {
            Object saved = invocation.callRealMethod();
            beforeCommit.countDown();
            if (!release.await(30, TimeUnit.SECONDS)) {
                throw new IllegalStateException("첫 요청 대기 시간 초과");
            }
            return saved;
        }).when(idempotencyRepository).save(eq(MEMBER), eq(UUID.fromString(firstKey)), any());

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            try {
                var firstResult = executor.submit(() -> result(first.send(firstKey)));
                assertThat(beforeCommit.await(15, TimeUnit.SECONDS)).isTrue();

                var secondResult = executor.submit(() -> result(second.send(UUID.randomUUID().toString())));
                // 삭제 여부를 먼저 확인한 뒤 회원 잠금을 요청하므로, 잠금 대기 중이면 그 확인은 이미 통과한 상태
                await().atMost(15, TimeUnit.SECONDS).until(this::isWaitingForMemberLock);
                assertThat(secondResult.isDone()).isFalse();

                release.countDown();
                return List.of(firstResult.get(15, TimeUnit.SECONDS), secondResult.get(15, TimeUnit.SECONDS));
            } finally {
                // 중간에 실패해도 첫 요청이 계속 멈춰 있지 않도록 해제
                release.countDown();
            }
        }
    }

    // 회원 잠금을 기다리는 요청이 있는지 확인
    private boolean isWaitingForMemberLock() {
        return count("""
                SELECT count(*) FROM pg_locks
                WHERE locktype = 'advisory' AND NOT granted
                  AND database = (SELECT oid FROM pg_database WHERE datname = current_database())
                """) == 1;
    }

    // 성공 시 상태 코드, 실패 시 상태 코드와 오류 코드
    private String result(ResultActions actions) throws Exception {
        var response = actions.andReturn().getResponse();
        if (response.getStatus() < 400) {
            return String.valueOf(response.getStatus());
        }
        return response.getStatus() + " "
                + mapper.readTree(response.getContentAsString()).get("businessCode").asString();
    }

    // 재시도할 수 있는 최종 실패 상태로 변경 (한도에 걸리지 않도록 다른 과목은 제거)
    private void failDocument() {
        jdbc.update("DELETE FROM tbl_member_material WHERE material_id = ?", LOCKED_DOCUMENT);
        jdbc.update("UPDATE tbl_source_processing_attempt SET status_code = 'FAILED' WHERE source_id = 11");
    }

    // 과목의 단계별 처리 이력
    private List<String> attempts(long documentId) {
        return jdbc.queryForList("""
                SELECT stage_code || ' ' || attempt_no || ' ' || status_code
                FROM tbl_source_processing_attempt JOIN tbl_member_material USING (source_id)
                WHERE material_id = ? ORDER BY source_attempt_id
                """, String.class, documentId);
    }

    // 자료 처리 재시도 요청
    private ResultActions retry(long documentId, String key) throws Exception {
        return mvc.perform(post("/v1/documents/{documentId}/retries", documentId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header("Idempotency-Key", key));
    }

    // 자료 1을 1번 프리셋으로 추가한 과목으로 변경
    private void addPreset() {
        jdbc.update("INSERT INTO tbl_source_preset (preset_id, source_id, preset_name) VALUES (1, 11, '생물 기초')");
        jdbc.update("INSERT INTO tbl_member_material_preset (material_id, preset_id) VALUES (11, 1)");
    }

    // 모든 소주제를 학습한 상태로 변경
    private void completeLearning(long documentId) {
        jdbc.update("UPDATE tbl_subject_progress SET completed_at = now() WHERE material_id = ?", documentId);
    }

    // 진도 번호, 현재 소주제, 완료 시각
    private String progressOf(long documentId) {
        return jdbc.queryForObject("""
                SELECT concat_ws('/', progress_id, coalesce(current_subtopic_id, 0), completed_at)
                FROM tbl_subject_progress WHERE material_id = ?
                """, String.class, documentId);
    }

    // 과목 삭제 요청 (요청 키 없음)
    private ResultActions remove(long documentId) throws Exception {
        return mvc.perform(delete("/v1/documents/{documentId}", documentId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    // 과목 삭제 요청 (요청 키 포함)
    private ResultActions remove(long documentId, String key) throws Exception {
        return mvc.perform(delete("/v1/documents/{documentId}", documentId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header("Idempotency-Key", key));
    }

    // 학습 자료 업로드 요청
    private ResultActions upload(MockMultipartFile file) throws Exception {
        return mvc.perform(multipart("/v1/documents").file(file)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header("Idempotency-Key", UUID.randomUUID().toString()));
    }

    // 1번 프리셋 선택 요청
    private ResultActions selectPreset() throws Exception {
        return mvc.perform(post("/v1/presets/1/selections")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header("Idempotency-Key", UUID.randomUUID().toString()));
    }

    // 기존 과목을 비우고 새 자료 업로드 후 처리 완료 상태로 변경
    private long uploadReadyDocument(MockMultipartFile file) throws Exception {
        jdbc.update("DELETE FROM tbl_member_material WHERE member_id = 1");
        String body = upload(file).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.restored").value(false))
                .andReturn().getResponse().getContentAsString();
        long documentId = mapper.readTree(body).get("documentId").asLong();
        jdbc.update("""
                UPDATE tbl_source_processing_attempt
                SET stage_code = 'CONTENT_GENERATION', status_code = 'COMPLETED',
                    started_at = now(), finished_at = now(), applied_at = now()
                WHERE stage_code = 'INDEXING'
                  AND source_id = (SELECT source_id FROM tbl_member_material WHERE material_id = ?)
                """, documentId);
        return documentId;
    }

    // 1년차 1월에 시작한 플래시카드 행동 추가
    private void startActivity(String planState) {
        jdbc.update("""
                INSERT INTO tbl_month_plan (month_plan_id, daughter_id, game_year, game_month, plan_state)
                VALUES (11, 11, 1, 1, ?)
                """, planState);
        jdbc.update("""
                INSERT INTO tbl_action_slot
                    (slot_id, month_plan_id, slot_no, activity_type, progress_id, status_code, subtopic_id, initial_stress)
                VALUES (11, 11, 1, 'FLASHCARD', 11, 'IN_PROGRESS', 11, 0)
                """);
    }

    // 상태 코드와 오류 코드 확인
    private static ResultActions expectError(ResultActions result, int statusCode, String businessCode)
            throws Exception {
        return result.andExpect(status().is(statusCode))
                .andExpect(jsonPath("$.businessCode").value(businessCode));
    }

    // 삭제 거절 시 과목, 보관 노트, 과목 잠금이 그대로인지 확인
    private void expectUnchanged() {
        assertThat(isRemoved(DOCUMENT)).isFalse();
        assertThat(archivedNoteCount(DOCUMENT)).isZero();
        assertThat(isLocked(LOCKED_DOCUMENT)).isTrue();
    }

    // 과목 삭제 여부
    private boolean isRemoved(long documentId) {
        return jdbc.queryForObject("SELECT removed_at IS NOT NULL FROM tbl_member_material WHERE material_id = ?",
                Boolean.class, documentId);
    }

    // 한도 초과로 잠긴 과목 여부
    private boolean isLocked(long documentId) {
        return jdbc.queryForObject("SELECT quota_locked FROM tbl_member_material WHERE material_id = ?",
                Boolean.class, documentId);
    }

    // 과목의 보관 노트 수
    private long archivedNoteCount(long documentId) {
        return count("SELECT count(*) FROM tbl_archived_note WHERE material_id = " + documentId);
    }

    // 저장된 행 수 조회
    private long count(String sql) {
        return jdbc.queryForObject(sql, Long.class);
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
