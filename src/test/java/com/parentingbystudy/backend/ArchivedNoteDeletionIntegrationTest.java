package com.parentingbystudy.backend;

import com.parentingbystudy.backend.auth.service.SessionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 보관된 정리 노트 삭제 통합 테스트 (DOC-API-009)
// 준비 데이터(auth007-data.sql): 회원 1의 과목 11 "자료 1"이 보관 노트 11번(엔딩 후 완료)으로 저장되어 있다.
// 한글 데이터가 Windows 기본 인코딩으로 읽혀 깨지지 않도록 UTF-8을 지정한다.
@SpringBootTest(properties = "app.jwt.secret=archived-note-integration-test-secret")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql(scripts = "/auth007-data.sql", config = @SqlConfig(encoding = "UTF-8"))
class ArchivedNoteDeletionIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private SessionService sessions;

    @Autowired
    private JdbcTemplate jdbc;

    // 회원 1과 회원 2가 같은 자료 11번의 노트를 각자 보관한 상태를 만든다.
    // 장과 칸은 두 회원이 함께 쓰는 공통 데이터다.
    @BeforeEach
    void archiveSameSourceForTwoMembers() {
        jdbc.update("INSERT INTO tbl_member_material(material_id, member_id, source_id, material_name) "
                + "VALUES (21, 2, 11, '같은 자료')");
        jdbc.update("INSERT INTO tbl_archived_note(archived_note_id, material_id, archive_reason) "
                + "VALUES (21, 21, 'ENDING_COMPLETED')");
        jdbc.update("INSERT INTO tbl_archived_note_chapter(archived_note_id, subtopic_id) VALUES (11, 11), (21, 11)");
        jdbc.update("INSERT INTO tbl_note_block(block_id, subtopic_id, block_no, block_type, render_payload) "
                + "VALUES (1, 11, 1, 'QA', '{\"content\":\"내용\"}')");
        jdbc.update("INSERT INTO tbl_note_block_evidence(block_id, locator_id, evidence_excerpt) VALUES (1, 11, '근거')");
    }

    @Test
    void deletesOnlyOwnArchiveAndKeepsSharedData() throws Exception {
        int materials = count("tbl_member_material");

        deleteNote(1, "11").andExpect(status().isNoContent()).andExpect(content().string(""));

        // 삭제한 노트는 목록에서 사라진다.
        mvc.perform(get("/v1/archived-notes").header(HttpHeaders.AUTHORIZATION, "Bearer " + sessions.issue(1L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.notes").isEmpty());
        // 회원 2의 보관 노트와 그 장은 그대로 남는다.
        assertThat(jdbc.queryForList("SELECT archived_note_id FROM tbl_archived_note", Long.class)).containsExactly(21L);
        assertThat(jdbc.queryForList("SELECT archived_note_id FROM tbl_archived_note_chapter", Long.class))
                .containsExactly(21L);
        // 회원의 과목과 공통 노트(장, 칸, 근거)도 지워지지 않는다.
        assertThat(count("tbl_member_material")).isEqualTo(materials);
        assertThat(count("tbl_subtopic")).isEqualTo(1);
        assertThat(count("tbl_note_block")).isEqualTo(1);
        assertThat(count("tbl_note_block_evidence")).isEqualTo(1);
    }

    @Test
    void returnsNotFoundForMissingOrAlreadyDeletedNote() throws Exception {
        deleteNote(1, "999")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode").value("ARCHIVED_NOTE_NOT_FOUND"));

        // 한 번 삭제한 노트를 다시 삭제하면 없는 노트로 알린다.
        deleteNote(1, "11").andExpect(status().isNoContent());
        deleteNote(1, "11")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode").value("ARCHIVED_NOTE_NOT_FOUND"));
    }

    @Test
    void retryWithSameKeyReturnsFirstSuccess() throws Exception {
        // 삭제는 됐지만 응답을 받지 못한 화면이 같은 키로 다시 보내면 404가 아니라 처음과 같은 204를 받는다.
        String key = UUID.randomUUID().toString();
        deleteNote(1, "11", key).andExpect(status().isNoContent()).andExpect(content().string(""));
        deleteNote(1, "11", key).andExpect(status().isNoContent()).andExpect(content().string(""));
        // 회원 2의 보관 노트는 재시도에도 그대로 남는다.
        assertThat(jdbc.queryForList("SELECT archived_note_id FROM tbl_archived_note", Long.class)).containsExactly(21L);

        // 새 키는 새 요청이므로 이미 삭제한 노트로 알린다.
        deleteNote(1, "11", UUID.randomUUID().toString())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode").value("ARCHIVED_NOTE_NOT_FOUND"));
        // 한 번 쓴 키로 다른 노트를 지우려는 요청은 거절한다.
        deleteNote(1, "999", key)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("IDEMPOTENCY_KEY_REUSED"));
    }

    @Test
    void rejectsMalformedKeyWithoutDeleting() throws Exception {
        // 요청 키는 UUID 형식이어야 한다. 형식이 틀리면 삭제하지 않고 400으로 알린다.
        deleteNote(1, "11", "not-a-uuid")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("Idempotency-Key"));
        // 두 회원의 보관 노트가 모두 그대로 남아 있다.
        assertThat(count("tbl_archived_note")).isEqualTo(2);
    }

    @Test
    void keyOfFailedRequestCanBeUsedAgain() throws Exception {
        // 실패한 요청(403, 404)은 키를 차지하지 않는다. 그래서 같은 키로 다시 요청할 수 있다.
        String key = UUID.randomUUID().toString();
        // 회원 2의 노트라서 403. 같은 키로 다시 보내도 409가 아니라 똑같이 403이다.
        for (int i = 0; i < 2; i++) {
            deleteNote(1, "21", key)
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.businessCode").value("ARCHIVED_NOTE_ACCESS_DENIED"));
        }
        // 없는 노트라서 404. 앞에서 403으로 실패한 키를 그대로 써도 키 재사용 오류(409)가 나지 않는다.
        deleteNote(1, "999", key)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode").value("ARCHIVED_NOTE_NOT_FOUND"));
        assertThat(count("tbl_archived_note")).isEqualTo(2);

        // 두 번 실패한 같은 키로 본인 노트를 지우면 정상으로 삭제된다.
        deleteNote(1, "11", key).andExpect(status().isNoContent());
        assertThat(jdbc.queryForList("SELECT archived_note_id FROM tbl_archived_note", Long.class)).containsExactly(21L);
    }

    @Test
    void concurrentDeletionsSucceedOnlyOnce() throws Exception {
        int materials = count("tbl_member_material");
        // 한 번 로그인한 화면에서 삭제 버튼을 연달아 누른 상황이다. 새로 로그인하면 이전 로그인이 풀리므로 토큰은 하나만 쓴다.
        String token = sessions.issue(1L);
        Callable<Integer> request = () -> mvc.perform(delete("/v1/archived-notes/11")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)).andReturn().getResponse().getStatus();
        var executor = Executors.newFixedThreadPool(2);
        // 테스트가 보관 기록을 먼저 잠가 둔다. 두 요청 모두 "본인 노트가 맞다"는 확인을 통과하고
        // 삭제 직전에 멈추게 하여, 가장 위험한 순간을 우연에 기대지 않고 매번 똑같이 만든다.
        try (var blocker = jdbc.getDataSource().getConnection()) {
            blocker.setAutoCommit(false);
            Future<Integer> first;
            Future<Integer> second;
            try (var statement = blocker.createStatement()) {
                statement.execute("SELECT 1 FROM tbl_archived_note WHERE archived_note_id = 11 FOR UPDATE");
                first = executor.submit(request);
                second = executor.submit(request);
                waitUntilTwoDeletionsAreBlocked();
            } finally {
                blocker.rollback(); // 잠금을 풀면 두 삭제가 이어서 실행된다.
            }
            // 한 요청만 삭제에 성공하고, 늦은 요청은 500이 아니라 없는 노트로 응답한다.
            assertThat(List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(204, 404);
        } finally {
            executor.shutdownNow();
        }

        // 삭제한 노트는 다시 열 수 없다.
        mvc.perform(get("/v1/archived-notes/11").header(HttpHeaders.AUTHORIZATION, "Bearer " + sessions.issue(1L)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode").value("ARCHIVED_NOTE_NOT_FOUND"));
        // 회원 1의 보관 기록과 그 장 연결만 사라지고, 같은 자료를 쓰는 회원 2의 것은 남는다.
        assertThat(jdbc.queryForList("SELECT archived_note_id FROM tbl_archived_note", Long.class)).containsExactly(21L);
        assertThat(jdbc.queryForList("SELECT archived_note_id FROM tbl_archived_note_chapter", Long.class))
                .containsExactly(21L);
        // 과목과 공통 소주제, 공통 노트는 그대로다.
        assertThat(count("tbl_member_material")).isEqualTo(materials);
        assertThat(count("tbl_subtopic")).isEqualTo(1);
        assertThat(count("tbl_note_block")).isEqualTo(1);
        assertThat(count("tbl_note_block_evidence")).isEqualTo(1);
    }

    @Test
    void concurrentDeletionsWithSameKeySucceedOnlyOnce() throws Exception {
        String token = sessions.issue(1L);
        String key = UUID.randomUUID().toString();
        Callable<Integer> request = () -> mvc.perform(delete("/v1/archived-notes/11")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header("Idempotency-Key", key)).andReturn().getResponse().getStatus();
        var executor = Executors.newFixedThreadPool(2);
        var finished = new ExecutorCompletionService<Integer>(executor);
        // 보관 기록을 테스트가 먼저 잠가, 키를 차지한 요청이 삭제 직전에 멈춰 있게 한다.
        try (var blocker = jdbc.getDataSource().getConnection()) {
            blocker.setAutoCommit(false);
            try (var statement = blocker.createStatement()) {
                statement.execute("SELECT 1 FROM tbl_archived_note WHERE archived_note_id = 11 FOR UPDATE");
                finished.submit(request);
                finished.submit(request);
                // 나중 요청은 기다리지 않고 바로 거절된다. 처리 중인 같은 키는 409로 응답하는 것이 공통 규칙이다.
                var rejected = finished.poll(20, TimeUnit.SECONDS);
                assertThat(rejected).isNotNull();
                assertThat(rejected.get()).isEqualTo(409);
            } finally {
                blocker.rollback(); // 잠금을 풀면 먼저 온 삭제가 이어서 실행된다.
            }
            var succeeded = finished.poll(20, TimeUnit.SECONDS);
            assertThat(succeeded).isNotNull();
            assertThat(succeeded.get()).isEqualTo(204);
        } finally {
            executor.shutdownNow();
        }
        // 거절된 쪽이 같은 키로 다시 보내면 처음 성공 결과를 받는다.
        assertThat(request.call()).isEqualTo(204);
    }

    // 두 삭제가 모두 잠금을 기다릴 때까지 확인한다. 20초 안에 그렇게 되지 않으면 실패로 끝낸다.
    private void waitUntilTwoDeletionsAreBlocked() throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (number("SELECT count(*) FROM pg_stat_activity WHERE wait_event_type = 'Lock' "
                + "AND query LIKE 'DELETE FROM tbl_archived_note%'") < 2) {
            assertThat(System.nanoTime()).as("두 삭제 요청이 잠금에서 대기해야 한다").isLessThan(deadline);
            Thread.sleep(20);
        }
    }

    @Test
    void rejectsOtherMembersNote() throws Exception {
        deleteNote(2, "11")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode").value("ARCHIVED_NOTE_ACCESS_DENIED"));
        // 거절된 요청은 아무것도 지우지 않는다.
        assertThat(count("tbl_archived_note")).isEqualTo(2);
    }

    @Test
    void requiresLogin() throws Exception {
        mvc.perform(delete("/v1/archived-notes/11"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("AUTHENTICATION_REQUIRED"));
        assertThat(count("tbl_archived_note")).isEqualTo(2);
    }

    // 해당 회원으로 로그인해 보관 노트 삭제를 요청한다.
    private ResultActions deleteNote(long memberId, String archivedNoteId) throws Exception {
        return mvc.perform(delete("/v1/archived-notes/" + archivedNoteId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + sessions.issue(memberId)));
    }

    // 요청 키를 함께 보내는 삭제 요청
    private ResultActions deleteNote(long memberId, String archivedNoteId, String key) throws Exception {
        return mvc.perform(delete("/v1/archived-notes/" + archivedNoteId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + sessions.issue(memberId))
                .header("Idempotency-Key", key));
    }

    // 테이블에 남아 있는 줄 수를 센다.
    private int count(String table) {
        return number("SELECT count(*) FROM " + table);
    }

    private int number(String sql) {
        return jdbc.queryForObject(sql, Integer.class);
    }
}
