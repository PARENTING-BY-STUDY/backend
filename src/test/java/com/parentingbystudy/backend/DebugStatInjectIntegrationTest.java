package com.parentingbystudy.backend;

import com.parentingbystudy.backend.auth.service.SessionService;
import com.parentingbystudy.backend.debug.entity.DebugAdjustment;
import com.parentingbystudy.backend.debug.repository.DebugAdjustmentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "app.jwt.secret=dbg-api-002-integration-test-secret-32bytes",
        "app.debug.enabled=true",
        "app.debug.admin-emails=admin@example.com,user@example.com"
})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql("/auth007-data.sql")
class DebugStatInjectIntegrationTest {

    private static final long GAME = 11L;

    @Autowired
    private MockMvc mvc;
    @Autowired
    private SessionService sessions;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ObjectMapper mapper;
    @MockitoSpyBean
    private DebugAdjustmentRepository adjustmentRepository;

    private String token;

    @BeforeEach
    void prepareStats() {
        token = sessions.issue(1L);
        jdbc.update("UPDATE tbl_daughter SET knowledge=10, logic=20, agility=30, sensitivity=40, stress=10, affection=50 WHERE daughter_id=11");
    }

    @Test
    void injectsFinalValuesAndRecordsOneFullSnapshotWithoutJudgment() throws Exception {
        jdbc.update("INSERT INTO tbl_emotion_assessment (daughter_id, emotion_code, game_year, game_month) VALUES (11, 'NEUTRAL', 1, 1)");
        long slotId = createRestSlot("COMPLETED");
        jdbc.update("INSERT INTO tbl_action_result (slot_id, knowledge_delta, stress_delta) VALUES (?, 2, -10)", slotId);
        UUID key = UUID.randomUUID();

        MvcResult result = inject(GAME, token, key.toString(), """
                {"stats":[{"code":"knowledge","value":150},{"code":"logic","value":120}],
                  "stress":200,"affection":0}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stats.length()").value(4))
                .andExpect(jsonPath("$.stats[0].code").value("knowledge"))
                .andExpect(jsonPath("$.stats[0].value").value(150))
                .andExpect(jsonPath("$.stats[1].value").value(120))
                .andExpect(jsonPath("$.stats[2].value").value(30))
                .andExpect(jsonPath("$.stats[3].value").value(40))
                .andExpect(jsonPath("$.stress").value(200))
                .andExpect(jsonPath("$.affection").value(0))
                .andReturn();

        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM tbl_debug_adjustment WHERE request_id = ?", key);
        assertThat(row).containsEntry("daughter_id", GAME).containsEntry("field_code", "STAT_INJECTION");
        assertThat((String) row.get("request_fingerprint")).isNotBlank();
        assertThat(row.get("adjusted_at")).isNotNull();
        JsonNode before = mapper.readTree((String) row.get("before_value"));
        JsonNode after = mapper.readTree((String) row.get("after_value"));
        assertThat(before.get("stats").get(0).get("value").intValue()).isEqualTo(10);
        assertThat(before.get("stress").intValue()).isEqualTo(10);
        assertThat(before.get("affection").intValue()).isEqualTo(50);
        assertThat(after).isEqualTo(mapper.readTree(result.getResponse().getContentAsString()));
        assertThat(mapper.readTree((String) row.get("response_body"))).isEqualTo(after);
        assertThat(auditCount()).isEqualTo(1);
        assertThat(stat("stress")).isEqualTo(200);
        assertThat(stat("affection")).isZero();
        assertThat(jdbc.queryForObject("SELECT lifecycle_state FROM tbl_daughter WHERE daughter_id=11", String.class))
                .isEqualTo("RAISING");
        assertThat(jdbc.queryForObject("SELECT emotion_code FROM tbl_emotion_assessment WHERE daughter_id=11", String.class))
                .isEqualTo("NEUTRAL");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM tbl_runaway WHERE daughter_id=11", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT initial_stress FROM tbl_action_slot WHERE slot_id=?", Integer.class, slotId))
                .isEqualTo(10);
        assertThat(jdbc.queryForObject("SELECT knowledge_delta FROM tbl_action_result WHERE slot_id=?", Integer.class, slotId))
                .isEqualTo(2);
    }

    @Test
    void acceptsPartialUpdateAndBothStatBoundaries() throws Exception {
        inject(GAME, token, UUID.randomUUID().toString(), """
                {"stats":[{"code":"agility","value":0},{"code":"sensitivity","value":200}],"affection":100}
                """).andExpect(status().isOk())
                .andExpect(jsonPath("$.stats[0].value").value(10))
                .andExpect(jsonPath("$.stats[2].value").value(0))
                .andExpect(jsonPath("$.stats[3].value").value(200))
                .andExpect(jsonPath("$.stress").value(10))
                .andExpect(jsonPath("$.affection").value(100));

        inject(GAME, token, UUID.randomUUID().toString(), """
                {"stats":[],"stress":0}
                """).andExpect(status().isOk());
        assertThat(stat("stress")).isZero();
        assertThat(stat("affection")).isEqualTo(100);
        assertThat(auditCount()).isEqualTo(2);
    }

    @Test
    void restoresFirstResponseForSameNormalizedRequestWithoutReapplying() throws Exception {
        String key = UUID.randomUUID().toString();
        MvcResult first = inject(GAME, token, key, """
                {"stats":[{"code":"knowledge","value":100},{"code":"logic","value":200}],"stress":50}
                """).andExpect(status().isOk()).andReturn();
        inject(GAME, token, UUID.randomUUID().toString(), """
                {"stats":[{"code":"knowledge","value":25}],"stress":60}
                """).andExpect(status().isOk());

        MvcResult replay = inject(GAME, token, key, """
                {"stress":50,"stats":[{"value":200,"code":"logic"},{"value":100,"code":"knowledge"}]}
                """).andExpect(status().isOk()).andReturn();
        assertThat(mapper.readTree(replay.getResponse().getContentAsString()))
                .isEqualTo(mapper.readTree(first.getResponse().getContentAsString()));
        assertThat(stat("knowledge")).isEqualTo(25);
        assertThat(stat("stress")).isEqualTo(60);
        assertThat(auditCount()).isEqualTo(2);
    }

    @Test
    void sameRequestIdWithDifferentInputOrMemberIsConflict() throws Exception {
        String key = UUID.randomUUID().toString();
        inject(GAME, token, key, "{\"stress\":70}").andExpect(status().isOk());
        inject(GAME, token, key, "{\"stress\":71}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("IDEMPOTENCY_KEY_REUSED"));
        inject(22L, sessions.issue(2L), key, "{\"stress\":70}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("IDEMPOTENCY_KEY_REUSED"));
        assertThat(stat("stress")).isEqualTo(70);
        assertThat(auditCount()).isEqualTo(1);
    }

    @Test
    void rejectsInProgressActionWithoutChangingStatsOrHistory() throws Exception {
        long slotId = createRestSlot("IN_PROGRESS");
        inject(GAME, token, UUID.randomUUID().toString(), "{\"stress\":200}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("SLOT_STATE_INVALID"))
                .andExpect(jsonPath("$.message").value("진행 중인 행동을 마친 뒤 수치를 변경해 주세요."));
        assertThat(stat("stress")).isEqualTo(10);
        assertThat(auditCount()).isZero();
        assertThat(jdbc.queryForObject("SELECT initial_stress FROM tbl_action_slot WHERE slot_id=?", Integer.class, slotId))
                .isEqualTo(10);
    }

    @Test
    void rejectsEndedGameWithoutChangingStatsOrHistory() throws Exception {
        jdbc.update("UPDATE tbl_daughter SET lifecycle_state='ENDED' WHERE daughter_id=11");
        inject(GAME, token, UUID.randomUUID().toString(), "{\"stress\":200}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("GAME_ENDED"))
                .andExpect(jsonPath("$.message").value("육성이 끝난 회차는 수치를 변경할 수 없습니다."));
        assertThat(stat("stress")).isEqualTo(10);
        assertThat(auditCount()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}", "[]", "null", "{\"stats\":[]}", "{\"stats\":null}", "{\"stats\":{}}",
            "{\"stats\":[null]}", "{\"stats\":[{}]}", "{\"stats\":[{\"code\":\"gold\",\"value\":10}]}",
            "{\"stats\":[{\"code\":\"knowledge\",\"value\":null}]}",
            "{\"stats\":[{\"code\":\"knowledge\",\"value\":201}],\"stress\":100}",
            "{\"stats\":[{\"code\":\"knowledge\",\"value\":1},{\"code\":\"knowledge\",\"value\":2}]}",
            "{\"stress\":null}", "{\"stress\":\"100\"}", "{\"stress\":1.5}", "{\"stress\":-1}",
            "{\"affection\":101}", "{\"affection\":100,\"stress\":201}", "{\"stats\":[{\"code\":\"logic\"}]}"
    })
    void rejectsInvalidValuesWithFieldErrorsWithoutPartialMutation(String body) throws Exception {
        inject(GAME, token, UUID.randomUUID().toString(), body).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("DEBUG_VALUE_OUT_OF_RANGE"))
                .andExpect(jsonPath("$.fieldErrors[0].field").isString());
        assertThat(stat("knowledge")).isEqualTo(10);
        assertThat(stat("stress")).isEqualTo(10);
        assertThat(stat("affection")).isEqualTo(50);
        assertThat(auditCount()).isZero();
    }

    @Test
    void requiresValidKeyAndOwnedExistingGame() throws Exception {
        mvc.perform(put("/v1/debug/games/11/stats").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType("application/json").content("{\"stress\":50}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"));
        inject(GAME, token, "invalid", "{\"stress\":50}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"));
        inject(999L, token, UUID.randomUUID().toString(), "{\"stress\":50}").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode").value("GAME_NOT_FOUND"));
        inject(22L, token, UUID.randomUUID().toString(), "{\"stress\":50}").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode").value("GAME_ACCESS_DENIED"));
        assertThat(auditCount()).isZero();
    }

    @Test
    void concurrentDifferentKeysPreserveBothPartialChanges() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var stress = executor.submit(() -> {
                start.await();
                return inject(GAME, token, UUID.randomUUID().toString(), "{\"stress\":120}")
                        .andReturn().getResponse().getStatus();
            });
            var affection = executor.submit(() -> {
                start.await();
                return inject(GAME, token, UUID.randomUUID().toString(), "{\"affection\":80}")
                        .andReturn().getResponse().getStatus();
            });
            start.countDown();
            assertThat(stress.get(30, TimeUnit.SECONDS)).isEqualTo(200);
            assertThat(affection.get(30, TimeUnit.SECONDS)).isEqualTo(200);
        }
        assertThat(stat("stress")).isEqualTo(120);
        assertThat(stat("affection")).isEqualTo(80);
        assertThat(auditCount()).isEqualTo(2);
    }

    @Test
    void concurrentSameKeyCreatesOnlyOneAudit() throws Exception {
        String key = UUID.randomUUID().toString();
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> {
                start.await();
                return inject(GAME, token, key, "{\"stress\":120}").andReturn().getResponse().getStatus();
            });
            var second = executor.submit(() -> {
                start.await();
                return inject(GAME, token, key, "{\"stress\":120}").andReturn().getResponse().getStatus();
            });
            start.countDown();
            assertThat(new Integer[]{first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS)})
                    .allMatch(code -> code == 200 || code == 409).contains(200);
        }
        assertThat(stat("stress")).isEqualTo(120);
        assertThat(auditCount()).isEqualTo(1);
    }

    @Test
    void auditSaveFailureRollsBackAllStatChangesAndCanRetrySameKey() throws Exception {
        String key = UUID.randomUUID().toString();
        doThrow(new IllegalStateException("조작 이력 저장 실패 테스트"))
                .when(adjustmentRepository).save(any(DebugAdjustment.class));
        inject(GAME, token, key, "{\"stats\":[{\"code\":\"knowledge\",\"value\":99}],\"stress\":120}")
                .andExpect(status().isInternalServerError());
        assertThat(stat("knowledge")).isEqualTo(10);
        assertThat(stat("stress")).isEqualTo(10);
        assertThat(auditCount()).isZero();
        reset(adjustmentRepository);
        inject(GAME, token, key, "{\"stats\":[{\"code\":\"knowledge\",\"value\":99}],\"stress\":120}")
                .andExpect(status().isOk());
        assertThat(stat("knowledge")).isEqualTo(99);
        assertThat(stat("stress")).isEqualTo(120);
        assertThat(auditCount()).isEqualTo(1);
    }

    private ResultActions inject(long gameId, String accessToken, String key, String body) throws Exception {
        return mvc.perform(put("/v1/debug/games/{gameId}/stats", gameId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                .header("Idempotency-Key", key).contentType("application/json").content(body));
    }

    private int stat(String column) {
        return jdbc.queryForObject("SELECT " + column + " FROM tbl_daughter WHERE daughter_id=11", Integer.class);
    }

    private int auditCount() {
        return jdbc.queryForObject("SELECT count(*) FROM tbl_debug_adjustment", Integer.class);
    }

    private long createRestSlot(String statusCode) {
        long planId = jdbc.queryForObject("""
                INSERT INTO tbl_month_plan (daughter_id, game_year, game_month, plan_state)
                VALUES (11, 1, 1, 'IN_PROGRESS') RETURNING month_plan_id
                """, Long.class);
        return jdbc.queryForObject("""
                INSERT INTO tbl_action_slot (month_plan_id, slot_no, activity_type, status_code, initial_stress)
                VALUES (?, 1, 'REST', ?, 10) RETURNING slot_id
                """, Long.class, planId, statusCode);
    }
}
