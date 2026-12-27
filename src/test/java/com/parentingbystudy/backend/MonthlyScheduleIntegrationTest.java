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

    @Test
    void createsMonthlyScheduleWithFlashcard() throws Exception {
        String token = sessions.issue(9601L);

        String request = """
                {
                  "slots": [
                    {"position": 1, "activityType": "FLASHCARD", "documentId": "9901"},
                    {"position": 2, "activityType": "REST"},
                    {"position": 3, "activityType": "REST"}
                  ]
                }
                """;

        // 현재 소주제에 플래시카드가 정확히 3장 있는 상태를 확인한다. (REQ-SCH-01)
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM tbl_flashcard
                WHERE subtopic_id = 9821
                """, Integer.class)).isEqualTo(3);

        // 최소 카드 수량을 충족한 과목은 플래시카드 활동으로 편성할 수 있다. (SCH-001, SCH-API-001)
        mvc.perform(schedule(
                        9701L, 1, 1, token,
                        UUID.randomUUID().toString(), request))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slots.length()").value(3))
                .andExpect(jsonPath("$.slots[0].position").value(1))
                .andExpect(jsonPath("$.slots[0].activityType").value("FLASHCARD"))
                .andExpect(jsonPath("$.slots[0].documentId").value("9901"));

        assertThat(jdbc.queryForObject("""
                SELECT activity_type
                FROM tbl_action_slot
                WHERE slot_no = 1
                """, String.class)).isEqualTo("FLASHCARD");

        assertThat(jdbc.queryForObject("""
                SELECT progress_id
                FROM tbl_action_slot
                WHERE slot_no = 1
                """, Long.class)).isEqualTo(9911L);

        assertThat(jdbc.queryForObject("""
                SELECT status_code
                FROM tbl_action_slot
                WHERE slot_no = 1
                """, String.class)).isEqualTo("NOT_STARTED");

        // 대상 소주제 확정과 카드 제시는 실제 행동칸 실행 시 처리한다. (SCH-API-001, ACT-API-014)
        assertThat(jdbc.queryForObject("""
                SELECT subtopic_id
                FROM tbl_action_slot
                WHERE slot_no = 1
                """, Long.class)).isNull();

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM tbl_slot_flashcard",
                Integer.class)).isZero();
    }

    @Test
    void rejectsFlashcardScheduleWithInsufficientCards() throws Exception {
        String token = sessions.issue(9601L);

        // 최소 카드 수량을 충족하지 못하는 상황을 재현한다. (SCH-001, REQ-SCH-01)
        jdbc.update("""
                DELETE FROM tbl_flashcard
                WHERE card_id = 9853
                """);

        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM tbl_flashcard
                WHERE subtopic_id = 9821
                """, Integer.class)).isEqualTo(2);

        String request = """
                {
                  "slots": [
                    {"position": 1, "activityType": "REST"},
                    {"position": 2, "activityType": "FLASHCARD", "documentId": "9901"},
                    {"position": 3, "activityType": "REST"}
                  ]
                }
                """;

        // 플래시카드가 최소 3장 미만이면 해당 활동의 편성을 거절한다. (SCH-001, SCH-API-001)
        mvc.perform(schedule(
                        9701L, 1, 1, token,
                        UUID.randomUUID().toString(), request))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode")
                        .value("SCHEDULE_INPUT_INVALID"))
                .andExpect(jsonPath("$.fieldErrors[0].field")
                        .value("activityType"));

        // 편성 검증에 실패하면 월간 일정과 행동칸을 함께 롤백한다. (SCH-API-001)
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM tbl_month_plan",
                Integer.class)).isZero();

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM tbl_action_slot",
                Integer.class)).isZero();
    }

    @ParameterizedTest
    @CsvSource({
            "9902, 400, SCHEDULE_INPUT_INVALID",
            "9903, 404, DOCUMENT_NOT_FOUND",
            "9904, 403, SUBSCRIPTION_REQUIRED",
            "9905, 403, DOCUMENT_ACCESS_DENIED",
            "999999, 404, DOCUMENT_NOT_FOUND"
    })
    void rejectsUnavailableFlashcardSubject(
            String documentId, int httpStatus,
            String errorCode) throws Exception {

        String token = sessions.issue(9601L);

        String request = """
                {
                  "slots": [
                    {"position": 1, "activityType": "REST"},
                    {"position": 2, "activityType": "FLASHCARD", "documentId": "%s"},
                    {"position": 3, "activityType": "REST"}
                  ]
                }
                """.formatted(documentId);

        // 플래시카드 편성 시 과목 소유권, 삭제 여부, 처리 완료 여부 및 구독 잠금 상태를 검증한다. (SCH-API-001)
        mvc.perform(schedule(
                        9701L, 1, 1, token,
                        UUID.randomUUID().toString(), request))
                .andExpect(status().is(httpStatus))
                .andExpect(jsonPath("$.businessCode").value(errorCode));

        // 과목 검증에 실패하면 월간 일정과 행동칸을 함께 롤백한다. (SCH-API-001)
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM tbl_month_plan",
                Integer.class)).isZero();

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM tbl_action_slot",
                Integer.class)).isZero();
    }

    @Test
    void rejectsFlashcardScheduleForCompletedSubject() throws Exception {
        String token = sessions.issue(9601L);

        // 정상 과목의 진도를 학습 완료 상태로 변경한다. (REQ-SCH-01)
        jdbc.update("""
                UPDATE tbl_subject_progress
                SET completed_at = CURRENT_TIMESTAMP
                WHERE progress_id = 9911
                """);

        String request = """
                {
                  "slots": [
                    {"position": 1, "activityType": "REST"},
                    {"position": 2, "activityType": "FLASHCARD", "documentId": "9901"},
                    {"position": 3, "activityType": "REST"}
                  ]
                }
                """;

        // 이미 학습을 완료한 과목은 새로운 학습 행동칸에 편성할 수 없다. (REQ-SCH-01, SCH-API-001)
        mvc.perform(schedule(
                        9701L, 1, 1, token,
                        UUID.randomUUID().toString(), request))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode")
                        .value("SCHEDULE_INPUT_INVALID"))
                .andExpect(jsonPath("$.fieldErrors[0].field")
                        .value("documentId"))
                .andExpect(jsonPath("$.fieldErrors[0].reason")
                        .value("이미 학습을 완료한 과목입니다."));

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM tbl_month_plan",
                Integer.class)).isZero();

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM tbl_action_slot",
                Integer.class)).isZero();
    }

    @Test
    void rejectsFlashcardScheduleWithoutDocumentId() throws Exception {
        String token = sessions.issue(9601L);

        String request = """
                {
                  "slots": [
                    {"position": 1, "activityType": "REST"},
                    {"position": 2, "activityType": "FLASHCARD"},
                    {"position": 3, "activityType": "REST"}
                  ]
                }
                """;

        // 플래시카드 행동칸에는 학습할 과목 ID를 반드시 지정해야 한다. (SCH-001, SCH-API-001)
        mvc.perform(schedule(
                        9701L, 1, 1, token,
                        UUID.randomUUID().toString(), request))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode")
                        .value("SCHEDULE_INPUT_INVALID"))
                .andExpect(jsonPath("$.fieldErrors[0].field")
                        .value("documentId"))
                .andExpect(jsonPath("$.fieldErrors[0].reason")
                        .value("학습할 과목을 지정해 주세요."));

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM tbl_month_plan",
                Integer.class)).isZero();

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM tbl_action_slot",
                Integer.class)).isZero();
    }

    // 대기를 해제하기 전에는 직접 일정을 편성해 대기를 우회할 수 없다. (SCH-API-002)
    @Test
    void rejectsScheduleWhileWaitingForSubtopic() throws Exception {
        jdbc.update("""
                INSERT INTO tbl_month_plan (daughter_id, game_year, game_month, plan_state)
                VALUES (9701, 1, 1, 'WAITING_FOR_SUBTOPIC')
                """);
        mvc.perform(schedule(9701L, 1, 1, sessions.issue(9601L), UUID.randomUUID().toString(), VALID_REQUEST))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("SCHEDULE_NOT_ALLOWED"));
        assertThat(jdbc.queryForObject("""
                SELECT plan_state FROM tbl_month_plan WHERE daughter_id = 9701 AND game_year = 1 AND game_month = 1
                """, String.class)).isEqualTo("WAITING_FOR_SUBTOPIC");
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

    @Test
    void rejectsImplicitJsonTypeConversion() throws Exception {
        String token = sessions.issue(9601L);

        // 문자열 순번, 소수 순번, 숫자 과목 ID 등을 자동 변환하지 않는다. (SCH-API-001)
        List<String> invalidRequests = List.of(
                VALID_REQUEST.replace("\"position\": 1", "\"position\": \"1\""),
                VALID_REQUEST.replace("\"position\": 1", "\"position\": 1.5"),
                VALID_REQUEST.replace("\"9901\"", "9901"),
                VALID_REQUEST.replace("\"TRUE_FALSE\"", "true")
        );

        for (String request : invalidRequests) {
            mvc.perform(schedule(
                            9701L, 1, 1, token,
                            UUID.randomUUID().toString(), request))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.businessCode")
                            .value("SCHEDULE_INPUT_INVALID"));
        }
    }

    @ParameterizedTest
    @CsvSource({
            "9902, 400, SCHEDULE_INPUT_INVALID",
            "9903, 404, DOCUMENT_NOT_FOUND",
            "9904, 403, SUBSCRIPTION_REQUIRED",
            "9906, 400, SCHEDULE_INPUT_INVALID",
            "999999, 404, DOCUMENT_NOT_FOUND"
    })
    void rejectsUnavailableSubject(
            String documentId, int httpStatus,
            String errorCode) throws Exception {

        String request = VALID_REQUEST.replace("9901", documentId);

        mvc.perform(schedule(
                        9701L, 1, 1, sessions.issue(9601L),
                        UUID.randomUUID().toString(), request))
                .andExpect(status().is(httpStatus))
                .andExpect(jsonPath("$.businessCode").value(errorCode));

        // 과목 검증에 실패하면 월간 일정과 행동칸을 함께 롤백한다. (SCH-API-001)
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM tbl_month_plan",
                Integer.class)).isZero();

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM tbl_action_slot",
                Integer.class)).isZero();
    }

    @Test
    void revalidatesSubjectWhenScheduleIsSubmittedAgain() throws Exception {
        String token = sessions.issue(9601L);
        String key = UUID.randomUUID().toString();

        String firstResponse = mvc.perform(schedule(
                        9701L, 1, 1, token, key, VALID_REQUEST))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        jdbc.update("""
            UPDATE tbl_member_material
            SET quota_locked = TRUE
            WHERE material_id = 9901
            """);

        // 동일 요청 키의 재시도는 저장된 성공 응답을 반환한다.
        mvc.perform(schedule(
                        9701L, 1, 1, token, key, VALID_REQUEST))
                .andExpect(status().isOk())
                .andExpect(content().json(firstResponse));

        // 새로운 요청은 현재 과목 잠금 상태를 다시 확인한다. (SCH-API-001)
        mvc.perform(schedule(
                        9701L, 1, 1, token,
                        UUID.randomUUID().toString(), VALID_REQUEST))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode")
                        .value("SUBSCRIPTION_REQUIRED"));
    }

    @Test
    void rejectsQuestionWithoutEvidence() throws Exception {
        // 타이머 O/X 기본 문항 하나의 원문 근거를 제거한다.
        jdbc.update("""
            DELETE FROM tbl_question_evidence
            WHERE question_id = 9861
            """);

        mvc.perform(schedule(
                        9701L, 1, 1, sessions.issue(9601L),
                        UUID.randomUUID().toString(), VALID_REQUEST))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode")
                        .value("SCHEDULE_INPUT_INVALID"));
    }

    @Test
    void rejectsMultipleChoiceQuestionWithoutEnoughOptions() throws Exception {
        // 보기 4개를 충족하지 못하는 객관식 문항은 편성 가능 수량에서 제외한다. (DOC-004)
        jdbc.update("""
            DELETE FROM tbl_question_option
            WHERE question_id = 9864
              AND option_no = 4
            """);

        mvc.perform(schedule(
                        9701L, 1, 1, sessions.issue(9601L),
                        UUID.randomUUID().toString(), VALID_REQUEST))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode")
                        .value("SCHEDULE_INPUT_INVALID"));
    }

    @Test
    void allowsReadySubjectDuringExtraQuestionGeneration() throws Exception {
        // 추가 출제는 기존 자료의 초기 처리 상태에 영향을 주지 않는다. (DOC-API-017)
        jdbc.update("""
            INSERT INTO tbl_source_processing_attempt (
                source_id, stage_code, attempt_no,
                status_code, validation_result
            )
            VALUES (
                9801, 'CONTENT_GENERATION', 2, 'PENDING',
                '{"purpose":"EXTRA_QUESTION","requestId":"sch001-extra",
                  "subjectiveKind":"DEFINITION","subtopicId":9821,
                  "conceptKey":"source:9801:PK"}'
            )
            """);

        mvc.perform(schedule(
                        9701L, 1, 1, sessions.issue(9601L),
                        UUID.randomUUID().toString(), VALID_REQUEST))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slots.length()").value(3));
    }

    @ParameterizedTest
    @CsvSource({
            "9603, 9703, 1, 1, DAUGHTER_RUNAWAY",
            "9604, 9704, 1, 10, SCHEDULE_NOT_ALLOWED",
            "9605, 9705, 6, 12, SCHEDULE_NOT_ALLOWED",
            "9601, 9701, 1, 2, SCHEDULE_NOT_ALLOWED"
    })
    void rejectsScheduleWhenGameIsUnavailable(
            long memberId, long gameId, int year,
            int month, String errorCode) throws Exception {

        mvc.perform(schedule(
                        gameId, year, month, sessions.issue(memberId),
                        UUID.randomUUID().toString(), VALID_REQUEST))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value(errorCode));
    }
}