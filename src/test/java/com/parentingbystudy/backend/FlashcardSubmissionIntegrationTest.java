package com.parentingbystudy.backend;

import com.parentingbystudy.backend.auth.service.SessionService;
import com.parentingbystudy.backend.learning.content.service.FlashcardBoxSaveService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 플래시카드 완료 제출 통합 테스트 (ACT-API-001)
// 한글 데이터가 Windows 기본 인코딩으로 읽혀 깨지지 않도록 UTF-8을 지정한다.
@SpringBootTest(properties = "app.jwt.secret=flashcard-integration-test-secret-32bytes")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql(scripts = "/act014-flashcard-data.sql", config = @SqlConfig(encoding = "UTF-8"))
class FlashcardSubmissionIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private SessionService sessions;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private FlashcardBoxSaveService boxSaveService;

    @Autowired
    private TransactionTemplate transaction;

    private String token;

    // 카드를 조회해 첫 번째 행동칸을 시작한 상태에서 테스트한다.
    @BeforeEach
    void startFirstSlot() throws Exception {
        token = sessions.issue(1);
        open(81);
    }

    @Test
    void completesSlotSavesCardAndGivesFirstReward() throws Exception {
        submit(81, key(), cards("PASS", "SAVE", "PASS"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.knowledgeDelta").value(1))
                .andExpect(jsonPath("$.stressDelta").value(0))
                .andExpect(jsonPath("$.keptCount").value(1));

        assertThat(slotStatus(81)).isEqualTo("COMPLETED");
        assertThat(knowledge()).isEqualTo(1);
        assertThat(number("SELECT stress FROM tbl_daughter WHERE daughter_id = 11")).isEqualTo(50);
        assertThat(number("SELECT knowledge_delta FROM tbl_action_result WHERE slot_id = 81")).isEqualTo(1);
        assertThat(number("SELECT count(*) FROM tbl_slot_flashcard WHERE slot_id = 81 AND chosen_at IS NOT NULL")).isEqualTo(3);
        assertThat(jdbc.queryForMap("SELECT card_id, subject_label_at_save FROM tbl_saved_flashcard"))
                .containsEntry("card_id", 62L).containsEntry("subject_label_at_save", "데이터베이스");
    }

    @Test
    void retryWithSameKeyDoesNotRepeatAnything() throws Exception {
        String key = key();
        submit(81, key, cards("SAVE", "PASS", "PASS")).andExpect(status().isOk());

        // 카드 순서만 다른 같은 선택은 같은 요청이다.
        submit(81, key, """
                {"cards":[{"cardId":"63","decision":"PASS"},{"cardId":"62","decision":"PASS"},{"cardId":"61","decision":"SAVE"}]}
                """).andExpect(status().isOk()).andExpect(jsonPath("$.knowledgeDelta").value(1));
        assertThat(knowledge()).isEqualTo(1);

        submit(81, key, cards("PASS", "PASS", "PASS"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("IDEMPOTENCY_KEY_REUSED"));
        submit(81, key(), cards("SAVE", "PASS", "PASS"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("SLOT_STATE_INVALID"));
    }

    @Test
    void secondCompletionOfSameSubtopicGivesNoRewardAndKeepsFirstSavedTime() throws Exception {
        submit(81, key(), cards("SAVE", "PASS", "PASS")).andExpect(status().isOk());
        jdbc.update("UPDATE tbl_saved_flashcard SET saved_at = '2026-01-01T00:00:00Z'");
        open(82);

        // 이미 보관한 카드를 다시 골라도 선택은 반영되고 보관함에는 한 장만 남는다.
        submit(82, key(), cards("SAVE", "PASS", "PASS"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.knowledgeDelta").value(0))
                .andExpect(jsonPath("$.keptCount").value(1));
        assertThat(knowledge()).isEqualTo(1);
        assertThat(number("SELECT count(*) FROM tbl_saved_flashcard WHERE saved_at = '2026-01-01T00:00:00Z'")).isEqualTo(1);
        assertThat(number("SELECT count(*) FROM tbl_saved_flashcard")).isEqualTo(1);
    }

    @Test
    void recordsRewardEvenWhenKnowledgeIsAtMaximum() throws Exception {
        jdbc.update("UPDATE tbl_daughter SET knowledge = 200 WHERE daughter_id = 11");
        submit(81, key(), cards("PASS", "PASS", "PASS"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.knowledgeDelta").value(0));
        assertThat(jdbc.queryForObject("SELECT flashcard_reward_granted FROM tbl_chapter_unlock", Boolean.class)).isTrue();
    }

    @Test
    void removesOldestCardsWhenBoxExceedsFifty() throws Exception {
        fillBoxWithFortyNineCards();

        submit(81, key(), cards("SAVE", "SAVE", "SAVE")).andExpect(status().isOk());

        // 52장이 되므로 가장 오래된 101, 102번이 빠진다.
        assertThat(number("SELECT count(*) FROM tbl_saved_flashcard")).isEqualTo(50);
        assertThat(number("SELECT count(*) FROM tbl_saved_flashcard WHERE card_id IN (101, 102)")).isZero();
        assertThat(number("SELECT count(*) FROM tbl_saved_flashcard WHERE card_id IN (61, 62, 63, 103)")).isEqualTo(4);
    }

    @Test
    void concurrentSavesNeverExceedFiftyCards() throws Exception {
        // 49장이 있는 보관함에 두 요청이 동시에 3장씩 보관하는 상황을 만든다.
        fillBoxWithFortyNineCards();
        CountDownLatch firstSaved = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> transaction.executeWithoutResult(status -> {
                boxSaveService.saveCards(1, "데이터베이스", List.of(61L, 62L, 63L), Instant.now());
                firstSaved.countDown();
                // 커밋을 잠시 늦춰 두 번째 요청이 그 사이에 들어오게 한다.
                sleep(700);
            }));
            var second = executor.submit(() -> {
                firstSaved.await();
                transaction.executeWithoutResult(status ->
                        boxSaveService.saveCards(1, "데이터베이스", List.of(65L, 66L, 67L), Instant.now()));
                return null;
            });
            first.get();
            second.get();
        }

        // 잠금이 없으면 두 번째 요청이 첫 번째 저장을 보지 못해 50장을 넘는다.
        assertThat(number("SELECT count(*) FROM tbl_saved_flashcard")).isEqualTo(50);
        assertThat(number("SELECT count(*) FROM tbl_saved_flashcard WHERE card_id BETWEEN 61 AND 67")).isEqualTo(6);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"cards\":[{\"cardId\":\"61\",\"decision\":\"PASS\"}]}",
            "{\"cards\":[{\"cardId\":\"61\",\"decision\":\"PASS\"},{\"cardId\":\"62\",\"decision\":\"KEEP\"},{\"cardId\":\"63\",\"decision\":\"PASS\"}]}",
            "{\"cards\":[{\"cardId\":\"61\",\"decision\":\"PASS\"},{\"cardId\":\"61\",\"decision\":\"SAVE\"},{\"cardId\":\"63\",\"decision\":\"PASS\"}]}",
            "{\"cards\":[{\"cardId\":\"61\",\"decision\":\"PASS\"},{\"cardId\":\"62\",\"decision\":\"PASS\"},{\"cardId\":\"64\",\"decision\":\"PASS\"}]}",
            "{\"cards\":[{\"cardId\":\"61\",\"decision\":\"PASS\"},{\"cardId\":\"62\",\"decision\":\"PASS\"},{\"cardId\":\"x\",\"decision\":\"PASS\"}]}",
            "{\"cards\":[{\"cardId\":\"61\",\"decision\":\"PASS\"},null,{\"cardId\":\"63\",\"decision\":\"PASS\"}]}"
    })
    void rejectsInvalidCards(String body) throws Exception {
        submit(81, key(), body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors").isNotEmpty());
        assertThat(slotStatus(81)).isEqualTo("IN_PROGRESS");
        assertThat(number("SELECT count(*) FROM tbl_slot_flashcard WHERE choice_code IS NOT NULL")).isZero();
    }

    @Test
    void rejectsSlotThatHasNotStartedAndMissingKey() throws Exception {
        submit(82, key(), cards("PASS", "PASS", "PASS"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("SLOT_STATE_INVALID"));

        mvc.perform(post("/v1/games/11/activity-slots/81/flashcards/submissions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(cards("PASS", "PASS", "PASS")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("Idempotency-Key"));
    }

    @Test
    void requiresLogin() throws Exception {
        // 로그인 토큰 없이 제출하면 401이고 행동칸은 진행 중 그대로다.
        mvc.perform(post("/v1/games/11/activity-slots/81/flashcards/submissions")
                        .header("Idempotency-Key", key())
                        .contentType(MediaType.APPLICATION_JSON).content(cards("PASS", "PASS", "PASS")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("AUTHENTICATION_REQUIRED"));
        assertThat(slotStatus(81)).isEqualTo("IN_PROGRESS");
    }

    @Test
    void rejectsLockedSubjectWithoutReward() throws Exception {
        jdbc.update("UPDATE tbl_member_material SET quota_locked = TRUE");
        submit(81, key(), cards("SAVE", "SAVE", "SAVE"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode").value("SUBSCRIPTION_REQUIRED"));
        assertThat(knowledge()).isZero();
        assertThat(number("SELECT count(*) FROM tbl_saved_flashcard")).isZero();
    }

    @Test
    void concurrentSubmissionsCompleteOnlyOnce() throws Exception {
        // 서로 다른 키로 동시에 제출해도 한 요청만 성공해야 한다.
        Callable<Integer> request = () -> submit(81, key(), cards("SAVE", "PASS", "PASS")).andReturn().getResponse().getStatus();
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(request);
            var second = executor.submit(request);
            assertThat(new int[]{first.get(), second.get()}).containsExactlyInAnyOrder(200, 409);
        }
        assertThat(knowledge()).isEqualTo(1);
    }

    // 카드 49장(101-149번)을 오래된 순서로 미리 보관한다.
    private void fillBoxWithFortyNineCards() {
        jdbc.update("""
                INSERT INTO tbl_flashcard(card_id, subtopic_id, term, meaning, locator_id)
                SELECT n, 52, '용어' || n, '뜻', 55 FROM generate_series(101, 149) n
                """);
        jdbc.update("""
                INSERT INTO tbl_saved_flashcard(member_id, card_id, subject_label_at_save, saved_at)
                SELECT 1, n, '데이터베이스', TIMESTAMPTZ '2026-01-01T00:00:00Z' + n * INTERVAL '1 minute'
                FROM generate_series(101, 149) n
                """);
    }

    private void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    private void open(long slotId) throws Exception {
        mvc.perform(get("/v1/games/11/activity-slots/{slotId}/flashcards", slotId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)).andExpect(status().isOk());
    }

    private ResultActions submit(long slotId, String key, String body) throws Exception {
        return mvc.perform(post("/v1/games/11/activity-slots/{slotId}/flashcards/submissions", slotId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    // 61, 62, 63번 카드의 선택을 차례로 담은 요청 본문을 만든다.
    private String cards(String first, String second, String third) {
        return """
                {"cards":[{"cardId":"61","decision":"%s"},{"cardId":"62","decision":"%s"},{"cardId":"63","decision":"%s"}]}
                """.formatted(first, second, third);
    }

    private String key() {
        return UUID.randomUUID().toString();
    }

    private String slotStatus(long slotId) {
        return jdbc.queryForObject("SELECT status_code FROM tbl_action_slot WHERE slot_id = ?", String.class, slotId);
    }

    private int knowledge() {
        return number("SELECT knowledge FROM tbl_daughter WHERE daughter_id = 11");
    }

    private int number(String sql) {
        return jdbc.queryForObject(sql, Integer.class);
    }
}
