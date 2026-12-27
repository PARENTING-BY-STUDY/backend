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
import org.springframework.test.context.jdbc.SqlConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "app.jwt.secret=dbg-api-001-integration-test-secret-32bytes",
        "app.debug.enabled=true",
        "app.debug.admin-emails=admin@example.com,user@example.com"
})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql(scripts = "/auth007-data.sql", config = @SqlConfig(encoding = "UTF-8"))
class DebugTimeJumpIntegrationTest {

    private static final long GAME = 11L;

    @Autowired
    private MockMvc mvc;
    @Autowired
    private SessionService sessions;
    @Autowired
    private JdbcTemplate jdbc;
    @MockitoSpyBean
    private DebugAdjustmentRepository adjustmentRepository;

    private String token;

    private static final String PATH = "/v1/debug/games/{gameId}/time-jumps";
    private static final String TARGET = """
            {"year":6,"month":12}
            """;

    @BeforeEach
    void login() {
        token = sessions.issue(1L);
    }

    @Test
    void jumpsToFinalMonthWithoutSimulatingSkippedMonths() throws Exception {
        // 메인 조회가 참조하는 회원 자료에 최초 처리 이력을 준비한다. (DBG-API-001)
        jdbc.update("""
        INSERT INTO tbl_source_processing_attempt (source_id, stage_code, attempt_no, status_code)
        SELECT DISTINCT source_id, 'INDEXING', 1, 'PENDING'
        FROM tbl_member_material
        WHERE member_id = 1 AND removed_at IS NULL
        """);
        UUID key = UUID.randomUUID();
        jump(GAME, key.toString(), TARGET)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gameId").value("11"))
                .andExpect(jsonPath("$.year").value(6))
                .andExpect(jsonPath("$.month").value(12));

        assertThat(planCount()).isOne();
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM tbl_debug_adjustment
                WHERE daughter_id = 11 AND request_id = ? AND field_code = 'YEAR_MONTH'
                  AND before_value::jsonb = '{"year":1,"month":1}'::jsonb
                  AND after_value::jsonb = '{"year":6,"month":12}'::jsonb
                """, Integer.class, key)).isOne();
        mvc.perform(get("/v1/games/{gameId}", GAME)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.year").value(6))
                .andExpect(jsonPath("$.month").value(12))
                .andExpect(jsonPath("$.daughter.age").value(17))
                .andExpect(jsonPath("$.daughter.appearanceStage").value(3));
    }

    @Test
    void preservesCompletedSlotAndReplaysWithoutMovingAgain() throws Exception {
        long slot = createRestSlot("COMPLETED");
        jdbc.update("INSERT INTO tbl_action_result (slot_id, stress_delta) VALUES (?, -10)", slot);
        String key = UUID.randomUUID().toString();
        jump(GAME, key, "{\"year\":3,\"month\":10}").andExpect(status().isOk());
        jump(GAME, UUID.randomUUID().toString(), "{\"year\":1,\"month\":1}").andExpect(status().isOk());

        // 10월 이동의 최초 응답을 재생하더라도 현재 위치는 1년 차 1월을 유지한다.
        jump(GAME, key, "{\"month\":10,\"year\":3}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.year").value(3))
                .andExpect(jsonPath("$.month").value(10));
        jump(GAME, key, TARGET).andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("IDEMPOTENCY_KEY_REUSED"));

        assertOriginalDate();
        assertThat(planCount()).isEqualTo(2);
        assertThat(auditCount()).isEqualTo(2);
        assertThat(jdbc.queryForObject("""
                SELECT stress_delta FROM tbl_action_result WHERE slot_id = ?
                """, Integer.class, slot)).isEqualTo(-10);
    }

    @Test
    void refusesInProgressSlotWithoutTouchingIt() throws Exception {
        long slot = createRestSlot("IN_PROGRESS");
        jump(GAME, UUID.randomUUID().toString(), TARGET)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("SLOT_STATE_INVALID"));
        assertThat(jdbc.queryForObject("SELECT status_code FROM tbl_action_slot WHERE slot_id = ?",
                String.class, slot)).isEqualTo("IN_PROGRESS");
        assertOriginalDate();
        assertThat(planCount()).isOne();
        assertThat(auditCount()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"RUNAWAY", "ENDED"})
    void rejectsBlockedGameWithoutChangingState(String state) throws Exception {
        jdbc.update("UPDATE tbl_daughter SET lifecycle_state=? WHERE daughter_id=11", state);
        jump(GAME, UUID.randomUUID().toString(), TARGET)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value(
                        state.equals("RUNAWAY") ? "DAUGHTER_RUNAWAY" : "GAME_ENDED"));
        assertThat(jdbc.queryForObject("SELECT lifecycle_state FROM tbl_daughter WHERE daughter_id=11",
                String.class)).isEqualTo(state);
        assertOriginalDate();
        assertThat(planCount()).isZero();
        assertThat(auditCount()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}", "[]", "{\"year\":null,\"month\":1}", "{\"year\":1,\"month\":null}",
            "{\"year\":0,\"month\":1}", "{\"year\":7,\"month\":1}",
            "{\"year\":1,\"month\":0}", "{\"year\":1,\"month\":13}",
            "{\"year\":\"1\",\"month\":1}", "{\"year\":1,\"month\":1.5}"
    })
    void rejectsInvalidDate(String body) throws Exception {
        jump(GAME, UUID.randomUUID().toString(), body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("DEBUG_VALUE_OUT_OF_RANGE"))
                .andExpect(jsonPath("$.fieldErrors[0].field").isString());
        assertOriginalDate();
        assertThat(auditCount()).isZero();
    }

    @Test
    void requiresOwnerAndValidKey() throws Exception {
        mvc.perform(post(PATH, GAME).header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType("application/json").content(TARGET))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"));
        jump(GAME, "invalid", TARGET).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"));
        jump(22L, UUID.randomUUID().toString(), TARGET).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode").value("GAME_ACCESS_DENIED"));
        jump(999L, UUID.randomUUID().toString(), TARGET).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode").value("GAME_NOT_FOUND"));
        assertThat(auditCount()).isZero();
    }

    @Test
    void rollsBackDateAndPlanWhenAuditFailsAndAllowsRetry() throws Exception {
        String key = UUID.randomUUID().toString();
        doThrow(new IllegalStateException("조작 이력 저장 실패 테스트"))
                .when(adjustmentRepository).save(any(DebugAdjustment.class));
        try {
            jump(GAME, key, TARGET).andExpect(status().isInternalServerError());
            assertOriginalDate();
            assertThat(planCount()).isZero();
            assertThat(auditCount()).isZero();
        } finally {
            reset(adjustmentRepository);
        }
        jump(GAME, key, TARGET).andExpect(status().isOk());
        assertThat(planCount()).isOne();
        assertThat(auditCount()).isOne();
    }

    private ResultActions jump(long gameId, String key, String body) throws Exception {
        return mvc.perform(post(PATH, gameId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header("Idempotency-Key", key).contentType("application/json").content(body));
    }

    private void assertOriginalDate() {
        assertThat(jdbc.queryForObject("""
                SELECT current_game_year = 1 AND current_game_month = 1
                FROM tbl_daughter WHERE daughter_id = 11
                """, Boolean.class)).isTrue();
    }

    private int planCount() {
        return jdbc.queryForObject("SELECT count(*) FROM tbl_month_plan WHERE daughter_id = 11", Integer.class);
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
