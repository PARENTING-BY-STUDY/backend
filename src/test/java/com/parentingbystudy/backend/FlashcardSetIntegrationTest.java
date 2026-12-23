package com.parentingbystudy.backend;

import com.parentingbystudy.backend.auth.service.SessionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 플래시카드 세트 조회 통합 테스트 (ACT-API-014)
// 한글 데이터가 Windows 기본 인코딩으로 읽혀 깨지지 않도록 UTF-8을 지정한다.
@SpringBootTest(properties = "app.jwt.secret=flashcard-integration-test-secret-32bytes")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql(scripts = "/act014-flashcard-data.sql", config = @SqlConfig(encoding = "UTF-8"))
class FlashcardSetIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private SessionService sessions;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void firstReadStartsSlotAndReturnsThreeCards() throws Exception {
        getCards(1, 11, "81")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cards.length()").value(3))
                .andExpect(jsonPath("$.cards[0].cardId").value("61"))
                .andExpect(jsonPath("$.cards[0].term").value("기본키"))
                .andExpect(jsonPath("$.cards[0].meaning").value("행을 구분하는 키"))
                .andExpect(jsonPath("$.cards[0].source.documentId").value("31"))
                .andExpect(jsonPath("$.cards[0].source.locator").value("1~3줄"));

        // 소주제, 시작 스트레스, 시작 감정, 진행 상태가 함께 저장된다.
        assertThat(jdbc.queryForMap("""
                SELECT status_code, subtopic_id, initial_stress, start_emotion_id FROM tbl_action_slot WHERE slot_id = 81
                """)).containsEntry("status_code", "IN_PROGRESS").containsEntry("subtopic_id", 51L)
                .containsEntry("initial_stress", 50).containsEntry("start_emotion_id", 15L);
        assertThat(planState()).isEqualTo("IN_PROGRESS");
        // 조회만으로는 보상을 주지 않는다.
        assertThat(count("tbl_action_result")).isZero();
        assertThat(jdbc.queryForObject("SELECT knowledge FROM tbl_daughter WHERE daughter_id = 11", Integer.class)).isZero();
    }

    @Test
    void rereadKeepsSameCardsEvenAfterSubtopicChanges() throws Exception {
        getCards(1, 11, "81").andExpect(status().isOk());
        jdbc.update("UPDATE tbl_subject_progress SET current_subtopic_id = 52 WHERE progress_id = 41");

        getCards(1, 11, "81")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cards[0].cardId").value("61"))
                .andExpect(jsonPath("$.cards[1].cardId").value("62"))
                .andExpect(jsonPath("$.cards[2].cardId").value("63"));
        assertThat(count("tbl_slot_flashcard")).isEqualTo(3);
    }

    @Test
    void completedSlotStillReturnsStoredCards() throws Exception {
        getCards(1, 11, "81").andExpect(status().isOk());
        jdbc.update("UPDATE tbl_action_slot SET status_code = 'COMPLETED' WHERE slot_id = 81");

        // 완료한 칸을 다시 조회해도 기존 카드를 같은 순서로 보여 준다.
        getCards(1, 11, "81")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cards.length()").value(3))
                .andExpect(jsonPath("$.cards[0].cardId").value("61"))
                .andExpect(jsonPath("$.cards[1].cardId").value("62"))
                .andExpect(jsonPath("$.cards[2].cardId").value("63"));

        // 조회만 했으므로 완료 상태는 그대로이고 카드 추가나 보상 지급도 없다.
        assertThat(jdbc.queryForObject("SELECT status_code FROM tbl_action_slot WHERE slot_id = 81", String.class))
                .isEqualTo("COMPLETED");
        assertThat(count("tbl_slot_flashcard")).isEqualTo(3);
        assertThat(count("tbl_action_result")).isZero();
    }

    @Test
    void requiresLogin() throws Exception {
        // 로그인 토큰 없이 요청하면 401이고 활동도 시작되지 않는다.
        mvc.perform(get("/v1/games/11/activity-slots/81/flashcards"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("AUTHENTICATION_REQUIRED"));
        assertNothingStarted();
    }

    @ParameterizedTest
    @CsvSource({
            "1, 11, 82, 409, SLOT_STATE_INVALID",  // 앞 칸이 끝나지 않음
            "1, 11, 83, 409, SLOT_STATE_INVALID",  // 휴식 칸
            "1, 11, 999, 404, SLOT_NOT_FOUND",     // 없는 칸
            "2, 12, 81, 404, SLOT_NOT_FOUND",      // 다른 딸의 칸
            "2, 11, 81, 403, GAME_ACCESS_DENIED"   // 다른 회원의 딸
    })
    void rejectsUnavailableSlot(long memberId, long gameId, String slotId, int status, String code) throws Exception {
        getCards(memberId, gameId, slotId)
                .andExpect(status().is(status))
                .andExpect(jsonPath("$.businessCode").value(code));
        assertNothingStarted();
    }

    // 편성한 뒤 과목이나 딸의 상태가 바뀌면 새 카드를 제공하지 않는다.
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "UPDATE tbl_member_material SET removed_at = CURRENT_TIMESTAMP | 404 | DOCUMENT_NOT_FOUND",
            "UPDATE tbl_member_material SET quota_locked = TRUE | 403 | SUBSCRIPTION_REQUIRED",
            "UPDATE tbl_source_processing_attempt SET status_code = 'PROCESSING', finished_at = NULL, applied_at = NULL WHERE stage_code = 'CONTENT_GENERATION' | 409 | SLOT_STATE_INVALID",
            "UPDATE tbl_daughter SET lifecycle_state = 'RUNAWAY' WHERE daughter_id = 11 | 409 | SLOT_STATE_INVALID",
            "UPDATE tbl_daughter SET current_game_month = 2 WHERE daughter_id = 11 | 409 | SLOT_STATE_INVALID",
            "DELETE FROM tbl_flashcard WHERE card_id IN (63, 64) | 409 | SLOT_STATE_INVALID",
            "DELETE FROM tbl_chapter_unlock | 409 | SLOT_STATE_INVALID",
            "UPDATE tbl_subject_progress SET current_subtopic_id = NULL | 409 | SLOT_STATE_INVALID"
    })
    void rejectsWhenLearningIsNotAvailable(String change, int status, String code) throws Exception {
        jdbc.update(change);
        getCards(1, 11, "81")
                .andExpect(status().is(status))
                .andExpect(jsonPath("$.businessCode").value(code));
        assertNothingStarted();
    }

    private void assertNothingStarted() {
        assertThat(count("tbl_slot_flashcard")).isZero();
        assertThat(planState()).isEqualTo("PLANNING");
    }

    private ResultActions getCards(long memberId, long gameId, String slotId) throws Exception {
        return mvc.perform(get("/v1/games/{gameId}/activity-slots/{slotId}/flashcards", gameId, slotId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + sessions.issue(memberId)));
    }

    private String planState() {
        return jdbc.queryForObject("SELECT plan_state FROM tbl_month_plan WHERE month_plan_id = 71", String.class);
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }
}
