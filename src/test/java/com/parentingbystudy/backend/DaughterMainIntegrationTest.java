package com.parentingbystudy.backend;

import com.parentingbystudy.backend.auth.service.SessionService;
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

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt.secret=daughter-main-integration-test-secret-32bytes")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql(scripts = "/act004-answer-data.sql", config = @SqlConfig(encoding = "UTF-8"))
class DaughterMainIntegrationTest {

    private static final long MEMBER_ID = 4101L;
    private static final long GAME_ID = 4201L;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private SessionService sessions;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void returnsStoredDaughterStatsEmotionGoldAndCurrentSchedule() throws Exception {
        jdbc.update("""
                UPDATE tbl_daughter SET affection = 71, knowledge = 25, logic = 32,
                    agility = 43, sensitivity = 54, stress = 65
                WHERE daughter_id = ?
                """, GAME_ID);
        jdbc.update("UPDATE tbl_member SET gold_balance = 3200, subtopic_auto_enabled = TRUE WHERE member_id = ?",
                MEMBER_ID);
        jdbc.update("""
                INSERT INTO tbl_emotion_assessment(daughter_id, emotion_code, assessed_at, game_year, game_month)
                VALUES (?, 'ANGRY', CURRENT_TIMESTAMP + INTERVAL '1 second', 1, 1)
                """, GAME_ID);

        main(MEMBER_ID, GAME_ID)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gameId").value("4201"))
                .andExpect(jsonPath("$.year").value(1))
                .andExpect(jsonPath("$.month").value(1))
                .andExpect(jsonPath("$.daughter.name").value("하나"))
                .andExpect(jsonPath("$.daughter.age").value(12))
                .andExpect(jsonPath("$.daughter.appearanceStage").value(1))
                .andExpect(jsonPath("$.stats.affection").value(71))
                .andExpect(jsonPath("$.stats.knowledge").value(25))
                .andExpect(jsonPath("$.stats.logic").value(32))
                .andExpect(jsonPath("$.stats.agility").value(43))
                .andExpect(jsonPath("$.stats.sensitivity").value(54))
                .andExpect(jsonPath("$.stats.stress").value(65))
                .andExpect(jsonPath("$.gold").value(3200))
                .andExpect(jsonPath("$.emotion").value("ANGRY"))
                .andExpect(jsonPath("$.subtopicAdvanceMode").value("AUTO"))
                .andExpect(jsonPath("$.schedule.slots", hasSize(3)))
                .andExpect(jsonPath("$.schedule.slots[0].slotId").value("4801"))
                .andExpect(jsonPath("$.schedule.slots[0].position").value(1))
                .andExpect(jsonPath("$.schedule.slots[0].activityType").value("MULTIPLE_CHOICE"))
                .andExpect(jsonPath("$.schedule.slots[0].documentId").value("4401"))
                .andExpect(jsonPath("$.schedule.slots[0].status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.schedule.slots[1].documentId").value(nullValue()))
                .andExpect(jsonPath("$.waitingForSubtopic").value(false))
                .andExpect(jsonPath("$.resumeCandidates", hasSize(0)))
                .andExpect(jsonPath("$.subjects", hasSize(1)))
                .andExpect(jsonPath("$.subjects[0].documentId").value("4401"))
                .andExpect(jsonPath("$.subjects[0].status").value("READY"))
                .andExpect(jsonPath("$.subjects[0].progress.currentSubtopicId").value("4501"))
                .andExpect(jsonPath("$.subjects[0].progress.completed").value(1))
                .andExpect(jsonPath("$.subjects[0].progress.total").value(1))
                .andExpect(jsonPath("$.subjects[0].progress.advanceEligible").value(false))
                .andExpect(jsonPath("$.subjects[0].progress.nextSubtopicAvailable").value(false))
                .andExpect(jsonPath("$.runaway").value(false))
                .andExpect(jsonPath("$.ending").value(nullValue()));
    }

    @Test
    void usesSameActivityTypeNamesAsMonthlySchedule() throws Exception {
        jdbc.update("""
                UPDATE tbl_action_slot
                SET activity_type = 'TIMED_OX', progress_id = 4601, subtopic_id = 4501
                WHERE slot_id = 4803
                """);
        jdbc.update("""
                UPDATE tbl_action_slot
                SET activity_type = 'WRITTEN_ANSWER', progress_id = 4601, subtopic_id = 4501
                WHERE slot_id = 4804
                """);

        main(MEMBER_ID, GAME_ID)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.schedule.slots[0].activityType").value("MULTIPLE_CHOICE"))
                .andExpect(jsonPath("$.schedule.slots[1].activityType").value("TRUE_FALSE"))
                .andExpect(jsonPath("$.schedule.slots[2].activityType").value("SUBJECTIVE"));

        jdbc.update("UPDATE tbl_action_slot SET activity_type = 'FLASHCARD' WHERE slot_id = 4803");
        jdbc.update("""
                UPDATE tbl_action_slot
                SET activity_type = 'REST', progress_id = NULL, subtopic_id = NULL
                WHERE slot_id = 4804
                """);

        main(MEMBER_ID, GAME_ID)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.schedule.slots[1].activityType").value("FLASHCARD"))
                .andExpect(jsonPath("$.schedule.slots[2].activityType").value("REST"));
    }

    @Test
    void restoresUnplannedAndFestivalMonthsWithoutPreviousSchedule() throws Exception {
        jdbc.update("UPDATE tbl_daughter SET current_game_year = 3, current_game_month = 2 WHERE daughter_id = ?", GAME_ID);

        main(MEMBER_ID, GAME_ID)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.year").value(3))
                .andExpect(jsonPath("$.daughter.age").value(14))
                .andExpect(jsonPath("$.daughter.appearanceStage").value(2))
                .andExpect(jsonPath("$.subtopicAdvanceMode").value("SELF"))
                .andExpect(jsonPath("$.schedule").value(nullValue()));

        jdbc.update("UPDATE tbl_daughter SET current_game_month = 10 WHERE daughter_id = ?", GAME_ID);
        main(MEMBER_ID, GAME_ID)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.month").value(10))
                .andExpect(jsonPath("$.schedule").value(nullValue()));
    }

    @Test
    void distinguishesAdvanceEligibilityFromNextSubtopicAvailability() throws Exception {
        jdbc.update("""
                INSERT INTO tbl_subtopic(subtopic_id, source_id, subtopic_title, sort_no, note_prepared_at)
                VALUES (4502, 4301, '인덱스', 2, CURRENT_TIMESTAMP)
                """);

        main(MEMBER_ID, GAME_ID)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subjects[0].progress.advanceEligible").value(false))
                .andExpect(jsonPath("$.subjects[0].progress.nextSubtopicAvailable").value(true));

        jdbc.update("""
                UPDATE tbl_slot_question SET opened_at = CURRENT_TIMESTAMP,
                    answered_at = CURRENT_TIMESTAMP, answer_state = 'SUBMITTED',
                    is_correct = (question_no <= 2), stress_delta = 0
                WHERE slot_id = 4801
                """);
        jdbc.update("UPDATE tbl_action_slot SET status_code = 'COMPLETED' WHERE slot_id = 4801");

        main(MEMBER_ID, GAME_ID)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subjects[0].progress.advanceEligible").value(true))
                .andExpect(jsonPath("$.subjects[0].progress.nextSubtopicAvailable").value(true));
    }

    @Test
    void distinguishesPendingNextSubtopicFromMissingMaterials() throws Exception {
        prepareWaitingAfterSixQuizzes();
        jdbc.update("""
                INSERT INTO tbl_subtopic(subtopic_id, source_id, subtopic_title, sort_no, note_prepared_at)
                VALUES (4502, 4301, '두 번째 장', 2, NULL), (4503, 4301, '세 번째 장', 3, CURRENT_TIMESTAMP)
                """);

        main(MEMBER_ID, GAME_ID)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.waitingForSubtopic").value(true))
                .andExpect(jsonPath("$.waitingForNextSubtopic").value(true))
                .andExpect(jsonPath("$.resumeCandidates", hasSize(0)));

        jdbc.update("UPDATE tbl_subtopic SET note_prepared_at = CURRENT_TIMESTAMP WHERE subtopic_id = 4502");
        main(MEMBER_ID, GAME_ID)
                .andExpect(jsonPath("$.waitingForNextSubtopic").value(false));
    }

    private void prepareWaitingAfterSixQuizzes() {
        jdbc.update("""
                INSERT INTO tbl_month_plan(month_plan_id, daughter_id, game_year, game_month, plan_state)
                VALUES (4703, ?, 1, 2, 'COMPLETED'), (4704, ?, 1, 3, 'COMPLETED'),
                       (4705, ?, 1, 4, 'WAITING_FOR_SUBTOPIC')
                """, GAME_ID, GAME_ID, GAME_ID);
        jdbc.update("""
                INSERT INTO tbl_action_slot(month_plan_id, slot_no, activity_type, progress_id, subtopic_id, status_code)
                SELECT 4703 + (n - 1) / 3, (n - 1) % 3 + 1, 'TIMED_OX', 4601, 4501, 'COMPLETED'
                FROM generate_series(1, 6) AS slots(n)
                """);
        jdbc.update("UPDATE tbl_daughter SET current_game_month = 4 WHERE daughter_id = ?", GAME_ID);
    }

    @Test
    void returnsOnlyUnstudiedResumeCandidatesWhileWaitingAndProcessingIdsAreNull() throws Exception {
        jdbc.update("UPDATE tbl_daughter SET current_game_month = 2 WHERE daughter_id = ?", GAME_ID);
        jdbc.update("""
                INSERT INTO tbl_month_plan(daughter_id, game_year, game_month, plan_state)
                VALUES (?, 1, 2, 'WAITING_FOR_SUBTOPIC')
                """, GAME_ID);
        jdbc.update("""
                INSERT INTO tbl_source(source_id, content_hash, file_format, size_bytes)
                VALUES (4302, repeat('b', 64), 'TXT', 10), (4303, repeat('c', 64), 'TXT', 10)
                """);
        jdbc.update("""
                INSERT INTO tbl_member_material(material_id, member_id, source_id, material_name)
                VALUES (4403, ?, 4302, '새 과목'), (4404, ?, 4303, '처리 대기 과목')
                """, MEMBER_ID, MEMBER_ID);
        jdbc.update("""
                INSERT INTO tbl_source_processing_attempt(source_id, stage_code, attempt_no,
                    status_code, finished_at, applied_at)
                VALUES (4302, 'CONTENT_GENERATION', 1, 'COMPLETED', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """);
        jdbc.update("""
                INSERT INTO tbl_source_processing_attempt(source_id, stage_code, attempt_no, status_code)
                VALUES (4303, 'INDEXING', 1, 'PENDING')
                """);
        jdbc.update("""
                INSERT INTO tbl_subtopic(subtopic_id, source_id, subtopic_title, sort_no, note_prepared_at)
                VALUES (4510, 4302, '처음 배우기', 1, CURRENT_TIMESTAMP)
                """);
        jdbc.update("INSERT INTO tbl_subject_progress(progress_id, material_id) VALUES (4603, 4403)");

        main(MEMBER_ID, GAME_ID)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.waitingForSubtopic").value(true))
                .andExpect(jsonPath("$.schedule").value(nullValue()))
                .andExpect(jsonPath("$.resumeCandidates", hasSize(2)))
                .andExpect(jsonPath("$.resumeCandidates[0].documentId").value("4403"))
                .andExpect(jsonPath("$.resumeCandidates[0].documentName").value("새 과목"))
                .andExpect(jsonPath("$.resumeCandidates[0].status").value("READY"))
                .andExpect(jsonPath("$.resumeCandidates[0].subtopicId").value("4510"))
                .andExpect(jsonPath("$.resumeCandidates[0].subtopicTitle").value("처음 배우기"))
                .andExpect(jsonPath("$.resumeCandidates[1].documentId").value("4404"))
                .andExpect(jsonPath("$.resumeCandidates[1].status").value("QUEUED"))
                .andExpect(jsonPath("$.resumeCandidates[1].subtopicId").value(nullValue()))
                .andExpect(jsonPath("$.resumeCandidates[1].subtopicTitle").value(nullValue()));
    }

    @Test
    void keepsNewCandidateWhileStudiedMaterialIsProcessing() throws Exception {
        prepareWaitingAfterSixQuizzes();
        jdbc.update("""
                INSERT INTO tbl_source_processing_attempt(source_id, stage_code, attempt_no, status_code)
                VALUES (4301, 'CONTENT_GENERATION', 2, 'PENDING')
                """);
        jdbc.update("""
                INSERT INTO tbl_source(source_id, content_hash, file_format, size_bytes)
                VALUES (4302, repeat('b', 64), 'TXT', 10)
                """);
        jdbc.update("""
                INSERT INTO tbl_member_material(material_id, member_id, source_id, material_name)
                VALUES (4403, ?, 4302, '새 과목')
                """, MEMBER_ID);
        jdbc.update("""
                INSERT INTO tbl_source_processing_attempt(source_id, stage_code, attempt_no, status_code)
                VALUES (4302, 'INDEXING', 1, 'PENDING')
                """);

        main(MEMBER_ID, GAME_ID)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.waitingForNextSubtopic").value(true))
                .andExpect(jsonPath("$.resumeCandidates", hasSize(1)))
                .andExpect(jsonPath("$.resumeCandidates[0].documentId").value("4403"));
    }

    @Test
    void excludesFailedDocumentsFromResumeCandidatesUntilRetryStarts() throws Exception {
        jdbc.update("UPDATE tbl_daughter SET current_game_month = 2 WHERE daughter_id = ?", GAME_ID);
        jdbc.update("""
                INSERT INTO tbl_month_plan(daughter_id, game_year, game_month, plan_state)
                VALUES (?, 1, 2, 'WAITING_FOR_SUBTOPIC')
                """, GAME_ID);
        jdbc.update("""
                INSERT INTO tbl_source(source_id, content_hash, file_format, size_bytes)
                VALUES (4302, repeat('b', 64), 'TXT', 10)
                """);
        jdbc.update("""
                INSERT INTO tbl_member_material(material_id, member_id, source_id, material_name)
                VALUES (4403, ?, 4302, '처리 실패 과목')
                """, MEMBER_ID);
        jdbc.update("""
                INSERT INTO tbl_source_processing_attempt(source_id, stage_code, attempt_no,
                    status_code, finished_at, applied_at)
                VALUES (4302, 'INDEXING', 1, 'FAILED', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """);

        main(MEMBER_ID, GAME_ID)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.waitingForSubtopic").value(true))
                .andExpect(jsonPath("$.resumeCandidates", hasSize(0)))
                .andExpect(jsonPath("$.subjects[1].documentId").value("4403"))
                .andExpect(jsonPath("$.subjects[1].status").value("FAILED"));

        jdbc.update("""
                INSERT INTO tbl_source_processing_attempt(source_id, stage_code, attempt_no, status_code)
                VALUES (4302, 'INDEXING', 2, 'PENDING')
                """);

        main(MEMBER_ID, GAME_ID)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resumeCandidates", hasSize(1)))
                .andExpect(jsonPath("$.resumeCandidates[0].documentId").value("4403"))
                .andExpect(jsonPath("$.resumeCandidates[0].status").value("PROCESSING"))
                .andExpect(jsonPath("$.resumeCandidates[0].subtopicId").value(nullValue()))
                .andExpect(jsonPath("$.resumeCandidates[0].subtopicTitle").value(nullValue()));
    }

    @Test
    void returnsRunawayStateWithoutReassessingEmotionOrChangingStats() throws Exception {
        jdbc.update("UPDATE tbl_daughter SET lifecycle_state = 'RUNAWAY', stress = 200 WHERE daughter_id = ?",
                GAME_ID);

        main(MEMBER_ID, GAME_ID)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.runaway").value(true))
                .andExpect(jsonPath("$.stats.stress").value(200))
                .andExpect(jsonPath("$.emotion").value("NEUTRAL"));

        main(MEMBER_ID, GAME_ID)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.runaway").value(true))
                .andExpect(jsonPath("$.stats.stress").value(200));
    }

    @Test
    void returnsEmptySubjectsForNewDaughterWithoutDocuments() throws Exception {
        jdbc.update("""
                INSERT INTO tbl_member(member_id, email, nickname, terms_agreed_at,
                    privacy_agreed_at, free_hint_next_reset_at)
                VALUES (4103, 'new-main@example.test', '새회원', CURRENT_TIMESTAMP,
                    CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """);
        jdbc.update("""
                INSERT INTO tbl_daughter(daughter_id, member_id, daughter_name, birth_month, birth_day, lifecycle_state)
                VALUES (4203, 4103, '가을', 1, 1, 'RAISING')
                """);

        main(4103L, 4203L)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.emotion").value("NEUTRAL"))
                .andExpect(jsonPath("$.subjects", hasSize(0)))
                .andExpect(jsonPath("$.schedule").value(nullValue()))
                .andExpect(jsonPath("$.resumeCandidates", hasSize(0)))
                .andExpect(jsonPath("$.ending").value(nullValue()));
    }

    @Test
    void returnsPersistedEndingAndSubjectProgressForEndedGame() throws Exception {
        jdbc.execute("TRUNCATE TABLE tbl_ending_catalog CASCADE");
        jdbc.update("""
                INSERT INTO tbl_ending_catalog(ending_id, ending_code, ending_name, grade_code, priority, access_code)
                VALUES (901, 'FARMER', '농부', 'E', 1, 'FREE')
                """);
        jdbc.update("""
                INSERT INTO tbl_daughter_ending(daughter_id, granted_ending_id, subscription_at_judgment)
                VALUES (?, 901, 'FREE')
                """, GAME_ID);
        jdbc.update("""
                UPDATE tbl_daughter SET lifecycle_state = 'ENDED', current_game_year = 6, current_game_month = 12
                WHERE daughter_id = ?
                """, GAME_ID);

        main(MEMBER_ID, GAME_ID)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ending.endingId").value("901"))
                .andExpect(jsonPath("$.ending.job").value("농부"))
                .andExpect(jsonPath("$.ending.grade").value("E"))
                .andExpect(jsonPath("$.subjects[0].progress.completed").value(1))
                .andExpect(jsonPath("$.runaway").value(false));
    }

    @Test
    void threeCompletedLearningSlotsGrantEligibilityWithoutPassingQuiz() throws Exception {
        jdbc.update("""
                INSERT INTO tbl_month_plan(month_plan_id, daughter_id, game_year, game_month, plan_state)
                VALUES (4703, ?, 1, 2, 'COMPLETED')
                """, GAME_ID);
        jdbc.update("""
                INSERT INTO tbl_action_slot(month_plan_id, slot_no, activity_type, progress_id, subtopic_id, status_code)
                VALUES (4703, 1, 'FLASHCARD', 4601, 4501, 'COMPLETED'),
                       (4703, 2, 'TIMED_OX', 4601, 4501, 'COMPLETED'),
                       (4703, 3, 'MULTIPLE_CHOICE', 4601, 4501, 'COMPLETED')
                """);
        jdbc.update("UPDATE tbl_daughter SET current_game_month = 3 WHERE daughter_id = ?", GAME_ID);

        main(MEMBER_ID, GAME_ID)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subjects[0].progress.advanceEligible").value(true))
                .andExpect(jsonPath("$.subjects[0].progress.nextSubtopicAvailable").value(false));
    }

    @Test
    void previousDaughtersPassedQuizDoesNotGrantAdvanceEligibility() throws Exception {
        jdbc.update("""
                INSERT INTO tbl_subtopic(subtopic_id, source_id, subtopic_title, sort_no, note_prepared_at)
                VALUES (4502, 4301, '인덱스', 2, CURRENT_TIMESTAMP)
                """);
        jdbc.update("""
                UPDATE tbl_slot_question SET opened_at = CURRENT_TIMESTAMP,
                    answered_at = CURRENT_TIMESTAMP, answer_state = 'SUBMITTED',
                    is_correct = (question_no <= 2), stress_delta = 0
                WHERE slot_id = 4801
                """);
        jdbc.update("UPDATE tbl_action_slot SET status_code = 'COMPLETED' WHERE slot_id = 4801");
        startSecondDaughter();

        main(MEMBER_ID, GAME_ID)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subjects[0].progress.advanceEligible").value(true));
        main(MEMBER_ID, 4203L)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subjects[0].progress.advanceEligible").value(false))
                .andExpect(jsonPath("$.subjects[0].progress.nextSubtopicAvailable").value(true));
    }

    @Test
    void countsCompletedLearningSlotsOnlyWithinCurrentDaughter() throws Exception {
        jdbc.update("""
                INSERT INTO tbl_month_plan(month_plan_id, daughter_id, game_year, game_month, plan_state)
                VALUES (4703, ?, 1, 2, 'COMPLETED')
                """, GAME_ID);
        jdbc.update("""
                INSERT INTO tbl_action_slot(month_plan_id, slot_no, activity_type, progress_id, subtopic_id, status_code)
                VALUES (4703, 1, 'FLASHCARD', 4601, 4501, 'COMPLETED'),
                       (4703, 2, 'TIMED_OX', 4601, 4501, 'COMPLETED'),
                       (4703, 3, 'MULTIPLE_CHOICE', 4601, 4501, 'COMPLETED')
                """);
        startSecondDaughter();
        jdbc.update("""
                INSERT INTO tbl_month_plan(month_plan_id, daughter_id, game_year, game_month, plan_state)
                VALUES (4704, 4203, 1, 1, 'IN_PROGRESS')
                """);
        jdbc.update("""
                INSERT INTO tbl_action_slot(month_plan_id, slot_no, activity_type, progress_id, subtopic_id, status_code)
                VALUES (4704, 1, 'FLASHCARD', 4601, 4501, 'COMPLETED'),
                       (4704, 2, 'TIMED_OX', 4601, 4501, 'COMPLETED'),
                       (4704, 3, 'MULTIPLE_CHOICE', 4601, 4501, 'NOT_STARTED')
                """);

        main(MEMBER_ID, 4203L)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subjects[0].progress.advanceEligible").value(false));

        jdbc.update("""
                UPDATE tbl_action_slot SET status_code = 'COMPLETED'
                WHERE month_plan_id = 4704 AND slot_no = 3
                """);

        main(MEMBER_ID, 4203L)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subjects[0].progress.advanceEligible").value(true));
    }

    private void startSecondDaughter() {
        jdbc.update("UPDATE tbl_daughter SET lifecycle_state = 'ENDED' WHERE daughter_id = ?", GAME_ID);
        jdbc.update("""
                INSERT INTO tbl_daughter(daughter_id, member_id, daughter_name, birth_month, birth_day, lifecycle_state)
                VALUES (4203, ?, '둘째', 1, 1, 'RAISING')
                """, MEMBER_ID);
    }

    @Test
    void enforcesAuthenticationAndGameOwnership() throws Exception {
        mvc.perform(get("/v1/games/" + GAME_ID))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("AUTHENTICATION_REQUIRED"));

        main(4102L, GAME_ID)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode").value("GAME_ACCESS_DENIED"));

        main(MEMBER_ID, 999999L)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode").value("GAME_NOT_FOUND"));
    }

    private ResultActions main(long memberId, long gameId) throws Exception {
        return mvc.perform(get("/v1/games/" + gameId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + sessions.issue(memberId)));
    }
}
