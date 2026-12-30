package com.parentingbystudy.backend;

import com.parentingbystudy.backend.auth.service.SessionService;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt.secret=doc-api-011-topic-preset-test-secret-32bytes")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql("/auth007-data.sql")
class TopicPresetSelectionIntegrationTest {

    private static final String PATH = "/v1/presets/{presetId}/selections";

    private final MockMvc mvc;
    private final SessionService sessions;
    private final JdbcTemplate jdbc;

    @Autowired
    TopicPresetSelectionIntegrationTest(MockMvc mvc, SessionService sessions, JdbcTemplate jdbc) {
        this.mvc = mvc;
        this.sessions = sessions;
        this.jdbc = jdbc;
    }

    @BeforeEach
    void registerPresets() {
        jdbc.update("""
                INSERT INTO tbl_source (source_id, content_hash, file_format, size_bytes)
                VALUES (31, repeat('e', 64), 'TXT', 10),
                       (32, repeat('f', 64), 'TXT', 10),
                       (33, repeat('1', 64), 'TXT', 10)
                """);
        jdbc.update("""
                INSERT INTO tbl_source_preset (preset_id, source_id, preset_name)
                VALUES (1, 31, '관계형 데이터베이스 기초'), (2, 32, '인덱스 기초'), (3, 33, '준비 중')
                """);
        jdbc.update("""
                INSERT INTO tbl_source_processing_attempt
                    (source_id, stage_code, attempt_no, status_code, finished_at, applied_at)
                VALUES (31, 'CONTENT_GENERATION', 1, 'COMPLETED', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
                       (32, 'CONTENT_GENERATION', 1, 'COMPLETED', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """);
        jdbc.update("""
                INSERT INTO tbl_subtopic (subtopic_id, source_id, subtopic_title, sort_no)
                VALUES (31, 31, '기본키', 1), (32, 32, '인덱스의 종류', 1)
                """);
        jdbc.update("DELETE FROM tbl_subscription_period");
    }

    @Test
    void createsAReadyDocumentLinkedToThePresetAndItsSharedContent() throws Exception {
        jdbc.update("UPDATE tbl_member_material SET removed_at = CURRENT_TIMESTAMP WHERE member_id = 2");
        String token = sessions.issue(2L);
        select("1", token, UUID.randomUUID())
                .andExpect(status().isCreated());

        long materialId = jdbc.queryForObject("""
                SELECT m.material_id
                FROM tbl_member_material m
                JOIN tbl_member_material_preset mp ON mp.material_id = m.material_id
                JOIN tbl_subject_progress sp ON sp.material_id = m.material_id
                WHERE m.member_id = 2 AND m.source_id = 31 AND mp.preset_id = 1
                  AND m.material_name = '관계형 데이터베이스 기초'
                """, Long.class);

        mvc.perform(get("/v1/documents/{documentId}", materialId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.curriculum.subtopics[0].subtopicId").value("31"));
    }

    @Test
    void replaysCreatedResponseAndRejectsKeyReuseOrNewDuplicateRequest() throws Exception {
        jdbc.update("UPDATE tbl_member_material SET removed_at = CURRENT_TIMESTAMP WHERE member_id = 2");
        String token = sessions.issue(2L);
        UUID requestKey = UUID.randomUUID();
        String response = select("1", token, requestKey)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.documentId").isString())
                .andExpect(jsonPath("$.status").value("READY"))
                .andReturn().getResponse().getContentAsString();

        select("1", token, requestKey)
                .andExpect(status().isCreated())
                .andExpect(content().json(response, JsonCompareMode.STRICT));
        select("2", token, requestKey)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("IDEMPOTENCY_KEY_REUSED"));
        select("1", token, UUID.randomUUID())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("PRESET_ALREADY_SELECTED"));
        assertThat(presetDocumentCount()).isEqualTo(1);
    }

    @Test
    void countsUploadedAndPresetDocumentsTowardTheFreeLimit() throws Exception {
        String token = sessions.issue(2L);
        select("1", token, UUID.randomUUID())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode").value("DOCUMENT_LIMIT_EXCEEDED"));

        jdbc.update("UPDATE tbl_member_material SET removed_at = CURRENT_TIMESTAMP WHERE member_id = 2");
        select("1", token, UUID.randomUUID()).andExpect(status().isCreated());
        select("2", token, UUID.randomUUID())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode").value("DOCUMENT_LIMIT_EXCEEDED"));
    }

    @Test
    void enforcesThePaidLimitAtTenSubjects() throws Exception {
        jdbc.update("""
                INSERT INTO tbl_subscription_period (member_id, starts_at, ends_at)
                VALUES (2, CURRENT_TIMESTAMP - interval '1 day', CURRENT_TIMESTAMP + interval '1 day')
                """);
        jdbc.update("""
                INSERT INTO tbl_source (source_id, content_hash, file_format, size_bytes)
                SELECT id, lpad(id::text, 64, '0'), 'TXT', 10 FROM generate_series(100, 107) AS id
                """);
        jdbc.update("""
                INSERT INTO tbl_member_material (member_id, source_id, material_name)
                SELECT 2, id, '보유 과목' FROM generate_series(100, 107) AS id
                """);

        String token = sessions.issue(2L);
        select("1", token, UUID.randomUUID()).andExpect(status().isCreated());
        select("2", token, UUID.randomUUID())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode").value("DOCUMENT_LIMIT_EXCEEDED"));
    }

    @Test
    void rejectsUnknownAndMalformedPresetIds() throws Exception {
        String token = sessions.issue(2L);
        select("999", token, UUID.randomUUID())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode").value("PRESET_NOT_FOUND"));
        select("invalid", token, UUID.randomUUID())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode").value("PRESET_NOT_FOUND"));
        assertThat(presetDocumentCount()).isZero();
    }

    @Test
    void requiresAuthenticationAndAnIdempotencyKey() throws Exception {
        mvc.perform(post(PATH, "1").header(IdempotencyKey.HEADER, UUID.randomUUID()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("AUTHENTICATION_REQUIRED"));
        mvc.perform(post(PATH, "1").header(HttpHeaders.AUTHORIZATION, "Bearer " + sessions.issue(2L)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"));
        assertThat(presetDocumentCount()).isZero();
    }

    @Test
    void rollsBackTheSelectionWhenTheSourceIsNotReady() throws Exception {
        jdbc.update("UPDATE tbl_member_material SET removed_at = CURRENT_TIMESTAMP WHERE member_id = 2");
        String token = sessions.issue(2L);

        select("3", token, UUID.randomUUID())
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.businessCode").value("INTERNAL_SERVER_ERROR"));
        assertThat(presetDocumentCount()).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM tbl_member_material WHERE member_id = 2 AND source_id = 33",
                Long.class)).isZero();
        select("1", token, UUID.randomUUID()).andExpect(status().isCreated());
    }

    private long presetDocumentCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM tbl_member_material_preset", Long.class);
    }

    private ResultActions select(String presetId, String token, UUID key) throws Exception {
        return mvc.perform(post(PATH, presetId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header(IdempotencyKey.HEADER, key));
    }
}
