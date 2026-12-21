package com.parentingbystudy.backend;

import com.parentingbystudy.backend.auth.service.SessionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.MvcResult;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;


import java.util.UUID;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;

@SpringBootTest(properties = "app.jwt.secret=sch001-integration-test-secret-32bytes")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql("/sch001-schedule-data.sql")
class MonthlyScheduleIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private SessionService sessions;

    @Autowired
    private JdbcTemplate jdbc;

    private static final String VALID_REQUEST = """
            {
              "slots": [
                {"position": 1, "activityType": "TRUE_FALSE", "documentId": "9901"},
                {"position": 2, "activityType": "MULTIPLE_CHOICE", "documentId": "9901"},
                {"position": 3, "activityType": "REST"}
              ]
            }
            """;

    @Test
    void createsMonthlySchedule() throws Exception {
        String token = sessions.issue(9601L);

        mvc.perform(schedule(
                        9701L, 1, 1, token,
                        UUID.randomUUID().toString(), VALID_REQUEST))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.year").value(1))
                .andExpect(jsonPath("$.month").value(1))
                .andExpect(jsonPath("$.slots.length()").value(3))
                .andExpect(jsonPath("$.slots[0].activityType").value("TRUE_FALSE"))
                .andExpect(jsonPath("$.slots[1].activityType").value("MULTIPLE_CHOICE"))
                .andExpect(jsonPath("$.slots[2].activityType").value("REST"))
                .andExpect(jsonPath("$.slots[2].documentId").doesNotExist());

        Integer slotCount = jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM tbl_action_slot s
                JOIN tbl_month_plan m
                  ON s.month_plan_id = m.month_plan_id
                WHERE m.daughter_id = ?
                """, Integer.class, 9701L);

        assertThat(slotCount).isEqualTo(3);
    }

    private MockHttpServletRequestBuilder schedule(
            long gameId, int year, int month,
            String token, String key, String body) {

        MockHttpServletRequestBuilder request = put(
                "/v1/games/{gameId}/years/{year}/months/{month}/schedule",
                gameId, year, month)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);

        if (key != null) {
            request.header("Idempotency-Key", key);
        }

        return request;
    }

    @Test
    void reusesSlotIdsOnRetry() throws Exception {
        String token = sessions.issue(9601L);
        String key = UUID.randomUUID().toString();

        MvcResult first = mvc.perform(schedule(
                        9701L, 1, 1, token, key, VALID_REQUEST))
                .andExpect(status().isOk())
                .andReturn();

        String firstResponse = first.getResponse().getContentAsString();

        mvc.perform(schedule(
                        9701L, 1, 1, token, key, VALID_REQUEST))
                .andExpect(status().isOk())
                .andExpect(content().json(firstResponse));

        mvc.perform(schedule(
                        9701L, 1, 1, token, null, VALID_REQUEST))
                .andExpect(status().isOk())
                .andExpect(content().json(firstResponse));

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM tbl_month_plan",
                Integer.class)).isEqualTo(1);

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM tbl_action_slot",
                Integer.class)).isEqualTo(3);
    }

    @Test
    void rejectsSameKeyWithDifferentRequest() throws Exception {
        String token = sessions.issue(9601L);
        String key = UUID.randomUUID().toString();

        mvc.perform(schedule(
                        9701L, 1, 1, token, key, VALID_REQUEST))
                .andExpect(status().isOk());

        String changedRequest =
                VALID_REQUEST.replace("TRUE_FALSE", "SUBJECTIVE");

        mvc.perform(schedule(
                        9701L, 1, 1, token, key, changedRequest))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode")
                        .value("IDEMPOTENCY_KEY_REUSED"));
    }

    @Test
    void replansBeforeFirstSlotStarts() throws Exception {
        String token = sessions.issue(9601L);

        mvc.perform(schedule(
                        9701L, 1, 1, token,
                        UUID.randomUUID().toString(), VALID_REQUEST))
                .andExpect(status().isOk());

        List<Long> beforeIds = jdbc.queryForList(
                "SELECT slot_id FROM tbl_action_slot ORDER BY slot_no",
                Long.class);

        String changedRequest = """
            {
              "slots": [
                {"position": 1, "activityType": "SUBJECTIVE", "documentId": "9906"},
                {"position": 2, "activityType": "MULTIPLE_CHOICE", "documentId": "9901"},
                {"position": 3, "activityType": "REST"}
              ]
            }
            """;

        mvc.perform(schedule(
                        9701L, 1, 1, token,
                        UUID.randomUUID().toString(), changedRequest))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slots[0].activityType").value("SUBJECTIVE"))
                .andExpect(jsonPath("$.slots[0].documentId").value("9906"));

        List<Long> afterIds = jdbc.queryForList(
                "SELECT slot_id FROM tbl_action_slot ORDER BY slot_no",
                Long.class);

        assertThat(afterIds).containsExactlyElementsOf(beforeIds);

        assertThat(jdbc.queryForObject(
                "SELECT progress_id FROM tbl_action_slot WHERE slot_no = 1",
                Long.class)).isEqualTo(9916L);
    }

    @Test
    void rejectsReplanningAfterFirstSlotStarts() throws Exception {
        String token = sessions.issue(9601L);

        mvc.perform(schedule(
                        9701L, 1, 1, token,
                        UUID.randomUUID().toString(), VALID_REQUEST))
                .andExpect(status().isOk());

        jdbc.update("""
            UPDATE tbl_month_plan
            SET plan_state = 'IN_PROGRESS'
            WHERE daughter_id = ?
            """, 9701L);

        jdbc.update("""
            UPDATE tbl_action_slot
            SET status_code = 'IN_PROGRESS',
                subtopic_id = 9821
            WHERE slot_no = 1
            """);

        String changedRequest =
                VALID_REQUEST.replace("MULTIPLE_CHOICE", "SUBJECTIVE");

        mvc.perform(schedule(
                        9701L, 1, 1, token,
                        UUID.randomUUID().toString(), changedRequest))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode")
                        .value("SCHEDULE_NOT_ALLOWED"));

        assertThat(jdbc.queryForObject(
                "SELECT activity_type FROM tbl_action_slot WHERE slot_no = 2",
                String.class)).isEqualTo("MULTIPLE_CHOICE");
    }

    @Test
    void allowsReplanningUnstartedSlotOfDeletedSubject() throws Exception {
        String token = sessions.issue(9601L);

        mvc.perform(schedule(
                        9701L, 1, 1, token,
                        UUID.randomUUID().toString(), VALID_REQUEST))
                .andExpect(status().isOk());

        List<Long> beforeIds = jdbc.queryForList(
                "SELECT slot_id FROM tbl_action_slot ORDER BY slot_no",
                Long.class);

        jdbc.update("""
            UPDATE tbl_month_plan
            SET plan_state = 'IN_PROGRESS'
            WHERE daughter_id = ?
            """, 9701L);

        jdbc.update("""
            UPDATE tbl_action_slot
            SET status_code = 'COMPLETED',
                subtopic_id = 9821
            WHERE slot_no = 1
            """);

        jdbc.update("""
            INSERT INTO tbl_action_result (slot_id, knowledge_delta)
            VALUES (?, 1)
            """, beforeIds.getFirst());

        jdbc.update("""
            UPDATE tbl_member_material
            SET removed_at = CURRENT_TIMESTAMP
            WHERE material_id = 9901
            """);

        String changedRequest = """
            {
              "slots": [
                {"position": 1, "activityType": "TRUE_FALSE", "documentId": "9901"},
                {"position": 2, "activityType": "SUBJECTIVE", "documentId": "9906"},
                {"position": 3, "activityType": "REST"}
              ]
            }
            """;

        mvc.perform(schedule(
                        9701L, 1, 1, token,
                        UUID.randomUUID().toString(), changedRequest))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slots[1].activityType").value("SUBJECTIVE"))
                .andExpect(jsonPath("$.slots[1].documentId").value("9906"));

        assertThat(jdbc.queryForList(
                "SELECT slot_id FROM tbl_action_slot ORDER BY slot_no",
                Long.class)).containsExactlyElementsOf(beforeIds);

        assertThat(jdbc.queryForObject(
                "SELECT status_code FROM tbl_action_slot WHERE slot_no = 1",
                String.class)).isEqualTo("COMPLETED");

        assertThat(jdbc.queryForObject(
                "SELECT knowledge_delta FROM tbl_action_result WHERE slot_id = ?",
                Integer.class, beforeIds.getFirst())).isEqualTo(1);

        assertThat(jdbc.queryForObject(
                "SELECT progress_id FROM tbl_action_slot WHERE slot_no = 2",
                Long.class)).isEqualTo(9916L);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            """
            {"slots":[
              {"position":1,"activityType":"REST"},
              {"position":2,"activityType":"REST"}
            ]}
            """,
            """
            {"slots":[
              {"position":1,"activityType":"REST"},
              {"position":1,"activityType":"REST"},
              {"position":3,"activityType":"REST"}
            ]}
            """,
            """
            {"slots":[
              {"position":1,"activityType":"INVALID"},
              {"position":2,"activityType":"REST"},
              {"position":3,"activityType":"REST"}
            ]}
            """,
            """
            {"slots":[
              {"position":1,"activityType":"TRUE_FALSE"},
              {"position":2,"activityType":"REST"},
              {"position":3,"activityType":"REST"}
            ]}
            """,
            """
            {"slots":[
              {"position":1,"activityType":"REST","documentId":"9901"},
              {"position":2,"activityType":"REST"},
              {"position":3,"activityType":"REST"}
            ]}
            """
    })
    void rejectsInvalidScheduleInput(String body) throws Exception {
        String token = sessions.issue(9601L);

        mvc.perform(schedule(
                        9701L, 1, 1, token,
                        UUID.randomUUID().toString(), body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode")
                        .value("SCHEDULE_INPUT_INVALID"));
    }

    @ParameterizedTest
    @CsvSource({"0, 1", "7, 1", "1, 0", "1, 13"})
    void rejectsInvalidYearOrMonth(int year, int month) throws Exception {
        String token = sessions.issue(9601L);

        mvc.perform(schedule(
                        9701L, year, month, token,
                        UUID.randomUUID().toString(), VALID_REQUEST))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode")
                        .value("SCHEDULE_INPUT_INVALID"));
    }

    @Test
    void rejectsOtherMembersGame() throws Exception {
        String token = sessions.issue(9601L);

        mvc.perform(schedule(
                        9702L, 1, 1, token,
                        UUID.randomUUID().toString(), VALID_REQUEST))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode")
                        .value("GAME_ACCESS_DENIED"));
    }

    @Test
    void rejectsOtherMembersDocument() throws Exception {
        String token = sessions.issue(9601L);

        String request = """
            {
              "slots": [
                {"position": 1, "activityType": "TRUE_FALSE", "documentId": "9901"},
                {"position": 2, "activityType": "MULTIPLE_CHOICE", "documentId": "9905"},
                {"position": 3, "activityType": "REST"}
              ]
            }
            """;

        mvc.perform(schedule(
                        9701L, 1, 1, token,
                        UUID.randomUUID().toString(), request))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode")
                        .value("DOCUMENT_ACCESS_DENIED"));

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM tbl_month_plan",
                Integer.class)).isZero();

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM tbl_action_slot",
                Integer.class)).isZero();
    }
}