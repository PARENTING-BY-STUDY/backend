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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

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

    @Test
    void staysInSameMonthUntilEverySlotIsCompleted() throws Exception {
        // 세 칸 중 두 칸만 마치면 달은 그대로이고 일정도 계속 진행 중이어야 한다.
        submit(81, key(), cards("PASS", "PASS", "PASS")).andExpect(status().isOk());
        open(82);
        submit(82, key(), cards("PASS", "PASS", "PASS")).andExpect(status().isOk());

        assertThat(gameMonth()).isEqualTo(1);
        assertThat(planState()).isEqualTo("IN_PROGRESS");
    }

    @Test
    void movesToNextMonthWhenLastSlotIsCompleted() throws Exception {
        startLastSlot();

        submit(83, key(), cards("PASS", "PASS", "PASS")).andExpect(status().isOk());

        // 이번 달 일정은 끝나고 딸은 1년 차 2월이 된다. (SCH-API-002)
        assertThat(slotStatus(83)).isEqualTo("COMPLETED");
        assertThat(planState()).isEqualTo("COMPLETED");
        assertThat(gameYear()).isEqualTo(1);
        assertThat(gameMonth()).isEqualTo(2);
        // 첫 완료 때 받은 지식 1이 달이 바뀐 뒤에도 그대로 남아 있다.
        assertThat(knowledge()).isEqualTo(1);
    }

    @Test
    void repeatedSubmissionMovesMonthOnlyOnce() throws Exception {
        startLastSlot();
        String key = key();
        submit(83, key, cards("PASS", "PASS", "PASS")).andExpect(status().isOk());

        // 응답을 받지 못해 같은 요청을 다시 보내면 처음 결과만 돌려주고 3월로 또 넘어가지 않는다.
        submit(83, key, cards("PASS", "PASS", "PASS")).andExpect(status().isOk());
        assertThat(gameMonth()).isEqualTo(2);

        // 새 키로 보내면 이미 끝난 칸이므로 거절하고, 달도 그대로 둔다.
        submit(83, key(), cards("PASS", "PASS", "PASS"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("SLOT_STATE_INVALID"));
        assertThat(gameMonth()).isEqualTo(2);
    }

    @Test
    void concurrentLastSubmissionsMoveMonthOnlyOnce() throws Exception {
        startLastSlot();
        // 마지막 칸을 서로 다른 키로 동시에 제출해도 한 요청만 성공하고 달은 한 번만 넘어간다.
        Callable<Integer> request = () -> submit(83, key(), cards("PASS", "PASS", "PASS")).andReturn().getResponse().getStatus();
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(request);
            var second = executor.submit(request);
            assertThat(new int[]{first.get(), second.get()}).containsExactlyInAnyOrder(200, 409);
        }
        assertThat(gameMonth()).isEqualTo(2);
    }

    @Test
    void cancelsWholeSubmissionWhenMonthTransitionFails() throws Exception {
        startLastSlot();
        // 12월을 끝내려면 그해 수확제 기록이 있어야 한다. 기록 없이 12월로 바꿔 전환이 실패하는 상황을 만든다. (SCH-API-003)
        jdbc.update("UPDATE tbl_daughter SET current_game_month = 12 WHERE daughter_id = 11");
        jdbc.update("UPDATE tbl_month_plan SET game_month = 12 WHERE month_plan_id = 71");
        String key = key();

        submit(83, key, cards("SAVE", "PASS", "PASS"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.businessCode").value("INTERNAL_SERVER_ERROR"));

        // 행동칸 완료, 카드 선택, 보관, 결과 기록이 모두 취소되어 제출 전 상태로 돌아간다.
        assertThat(slotStatus(83)).isEqualTo("IN_PROGRESS");
        assertThat(number("SELECT count(*) FROM tbl_slot_flashcard WHERE slot_id = 83 AND choice_code IS NOT NULL")).isZero();
        assertThat(number("SELECT count(*) FROM tbl_saved_flashcard")).isZero();
        assertThat(number("SELECT count(*) FROM tbl_action_result WHERE slot_id = 83")).isZero();
        assertThat(gameMonth()).isEqualTo(12);
        assertThat(planState()).isEqualTo("IN_PROGRESS");

        // 실패한 요청의 키는 기록되지 않는다. 원인이 해결되면 같은 키로 다시 보내 정상 처리할 수 있다.
        jdbc.update("""
                INSERT INTO tbl_festival(daughter_id, game_year, festival_state) VALUES (11, 1, 'SKIPPED')
                """);
        submit(83, key, cards("SAVE", "PASS", "PASS")).andExpect(status().isOk());
        assertThat(gameYear()).isEqualTo(2);
        assertThat(gameMonth()).isEqualTo(1);
    }

    @Test
    void cancelsFirstRewardWhenMonthTransitionFails() throws Exception {
        startLastSlotWithFirstReward();
        int knowledgeBefore = knowledge();
        // 수확제 기록 없이 12월을 끝내게 해서, 보상까지 준 뒤 마지막 단계인 월간 전환이 실패하게 만든다. (SCH-API-003)
        jdbc.update("UPDATE tbl_daughter SET current_game_month = 12 WHERE daughter_id = 11");
        jdbc.update("UPDATE tbl_month_plan SET game_month = 12 WHERE month_plan_id = 71");
        String key = key();

        submit(83, key, secondSubtopicCards()).andExpect(status().isInternalServerError());

        // 지식이 오르지 않았고, 보상을 받았다는 기록도 남지 않았다.
        // 기록만 남으면 다시 제출했을 때 이미 받은 것으로 처리되어 보상을 영영 받지 못한다. (ACT-001)
        assertThat(knowledge()).isEqualTo(knowledgeBefore);
        assertThat(secondSubtopicRewardGranted()).isFalse();

        // 원인을 해결하고 같은 키로 다시 보내면 정상 처리되고 지식은 정확히 1 오른다.
        jdbc.update("INSERT INTO tbl_festival(daughter_id, game_year, festival_state) VALUES (11, 1, 'SKIPPED')");
        submit(83, key, secondSubtopicCards())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.knowledgeDelta").value(1));
        assertThat(knowledge()).isEqualTo(knowledgeBefore + 1);
        assertThat(secondSubtopicRewardGranted()).isTrue();

        // 성공한 뒤 한 번 더 보내도 저장된 결과만 돌려주고 지식은 또 오르지 않는다.
        submit(83, key, secondSubtopicCards()).andExpect(status().isOk());
        assertThat(knowledge()).isEqualTo(knowledgeBefore + 1);
    }

    @Test
    void decidesEndingWhenLastSlotOfFinalMonthIsCompleted() throws Exception {
        moveToFinalMonth();
        startLastSlot();
        // 앞의 두 칸만 마친 상태에서는 아직 엔딩을 정하지 않는다.
        assertThat(lifecycleState()).isEqualTo("RAISING");
        assertThat(endingCount()).isZero();

        String key = key();
        submit(83, key, cards("PASS", "PASS", "PASS")).andExpect(status().isOk());

        // 다음 달이 없으므로 날짜는 그대로 두고, 엔딩을 정한 뒤 육성을 끝낸다. (END-API-001)
        assertThat(slotStatus(83)).isEqualTo("COMPLETED");
        assertThat(lifecycleState()).isEqualTo("ENDED");
        assertThat(endingCount()).isEqualTo(1);
        assertThat(gameYear()).isEqualTo(6);
        assertThat(gameMonth()).isEqualTo(12);

        // 응답을 받지 못해 같은 요청을 다시 보내도 처음 결과만 돌려주고 엔딩은 하나뿐이다.
        submit(83, key, cards("PASS", "PASS", "PASS")).andExpect(status().isOk());
        assertThat(endingCount()).isEqualTo(1);
    }

    @Test
    void decidesEndingImmediatelyWhenStressIsAtMaximumInFinalMonth() throws Exception {
        moveToFinalMonth();
        jdbc.update("UPDATE tbl_daughter SET stress = 200 WHERE daughter_id = 11");

        submit(81, key(), cards("PASS", "PASS", "PASS")).andExpect(status().isOk());

        // 스트레스가 최대이면 남은 칸을 기다리지 않고 바로 엔딩을 정한다. 퀴즈와 같은 규칙이다.
        assertThat(slotStatus(81)).isEqualTo("COMPLETED");
        assertThat(slotStatus(82)).isEqualTo("NOT_STARTED");
        assertThat(lifecycleState()).isEqualTo("ENDED");
        assertThat(endingCount()).isEqualTo(1);
    }

    @Test
    void concurrentLastSubmissionsDecideEndingOnlyOnce() throws Exception {
        moveToFinalMonth();
        startLastSlot();
        // 마지막 칸을 서로 다른 키로 동시에 제출해도 한 요청만 성공하고 엔딩은 하나만 기록된다.
        Callable<Integer> request = () -> submit(83, key(), cards("PASS", "PASS", "PASS")).andReturn().getResponse().getStatus();
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(request);
            var second = executor.submit(request);
            assertThat(new int[]{first.get(), second.get()}).containsExactlyInAnyOrder(200, 409);
        }
        assertThat(lifecycleState()).isEqualTo("ENDED");
        assertThat(endingCount()).isEqualTo(1);
    }

    @Test
    void cancelsWholeSubmissionWhenEndingFails() throws Exception {
        moveToFinalMonth();
        startLastSlot();
        // 엔딩 목록을 비워 판정이 실패하는 상황을 만든다.
        jdbc.execute("TRUNCATE TABLE tbl_ending_catalog CASCADE");
        String key = key();

        submit(83, key, cards("SAVE", "PASS", "PASS")).andExpect(status().isInternalServerError());

        // 칸만 완료되고 엔딩은 없는 상태가 남지 않도록 제출 전체가 취소된다.
        assertThat(slotStatus(83)).isEqualTo("IN_PROGRESS");
        assertThat(number("SELECT count(*) FROM tbl_slot_flashcard WHERE slot_id = 83 AND choice_code IS NOT NULL")).isZero();
        assertThat(number("SELECT count(*) FROM tbl_saved_flashcard")).isZero();
        assertThat(number("SELECT count(*) FROM tbl_action_result WHERE slot_id = 83")).isZero();
        assertThat(lifecycleState()).isEqualTo("RAISING");
        assertThat(endingCount()).isZero();

        // 원인이 해결되면 같은 키로 다시 보내 정상적으로 끝낼 수 있다.
        insertEndingCatalog();
        submit(83, key, cards("SAVE", "PASS", "PASS")).andExpect(status().isOk());
        assertThat(lifecycleState()).isEqualTo("ENDED");
        assertThat(endingCount()).isEqualTo(1);
    }

    @Test
    void concurrentSubmissionsWithSameKeyAreAppliedOnce() throws Exception {
        startLastSlotWithFirstReward();
        int knowledgeBefore = knowledge();
        String key = key();
        // 두 요청이 모두 준비될 때까지 기다렸다가 동시에 출발시킨다.
        CyclicBarrier start = new CyclicBarrier(2);
        Callable<MvcResult> request = () -> {
            start.await(10, TimeUnit.SECONDS);
            return submit(83, key, secondSubtopicCards()).andReturn();
        };

        var executor = Executors.newFixedThreadPool(2);
        CompletableFuture<MvcResult> first;
        CompletableFuture<MvcResult> second;
        // 딸 정보를 테스트가 먼저 잠가 둔다. 키를 차지한 요청은 이 잠금에서 멈추므로,
        // 다른 요청은 반드시 "같은 키를 처리하는 중"에 도착한다. 실행할 때마다 순서가 달라져 흔들리는 일을 막는다.
        try (var blocker = jdbc.getDataSource().getConnection()) {
            blocker.setAutoCommit(false);
            try (var statement = blocker.createStatement()) {
                statement.execute("SELECT 1 FROM tbl_daughter WHERE daughter_id = 11 FOR UPDATE");
                first = supply(request, executor);
                second = supply(request, executor);
                // 나중 요청은 기다리지 않고 바로 거절된다. 처리 중인 같은 키는 409로 응답하는 것이 공통 규칙이다.
                MvcResult rejected = (MvcResult) CompletableFuture.anyOf(first, second).get(20, TimeUnit.SECONDS);
                assertThat(rejected.getResponse().getStatus()).isEqualTo(409);
                assertThat(rejected.getResponse().getContentAsString()).contains("IDEMPOTENCY_KEY_REUSED");
            } finally {
                blocker.rollback(); // 잠금을 풀어 먼저 온 요청이 이어서 처리되게 한다.
            }
            // 시간 제한을 두어 문제가 생겨도 테스트가 끝없이 기다리지 않게 한다.
            assertThat(List.of(first.get(20, TimeUnit.SECONDS).getResponse().getStatus(),
                    second.get(20, TimeUnit.SECONDS).getResponse().getStatus())).containsExactlyInAnyOrder(200, 409);
        } finally {
            executor.shutdownNow();
        }
        assertAppliedOnce(knowledgeBefore);

        // 거절된 쪽이 같은 키로 다시 보내면 저장된 성공 결과를 받고, 아무것도 다시 바뀌지 않는다.
        submit(83, key, secondSubtopicCards())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.knowledgeDelta").value(1))
                .andExpect(jsonPath("$.keptCount").value(1));
        assertAppliedOnce(knowledgeBefore);
    }

    // 마지막 칸의 제출이 정확히 한 번만 반영됐는지 확인한다.
    private void assertAppliedOnce(int knowledgeBefore) {
        assertThat(gameMonth()).isEqualTo(2);
        assertThat(knowledge()).isEqualTo(knowledgeBefore + 1);
        assertThat(secondSubtopicRewardGranted()).isTrue();
        assertThat(number("SELECT count(*) FROM tbl_slot_flashcard WHERE slot_id = 83 AND chosen_at IS NOT NULL")).isEqualTo(3);
        assertThat(number("SELECT count(*) FROM tbl_saved_flashcard")).isEqualTo(1);
        assertThat(number("SELECT count(*) FROM tbl_action_result WHERE slot_id = 83")).isEqualTo(1);
    }

    // 요청을 다른 스레드에서 실행한다. 요청 중에 난 오류는 결과를 꺼낼 때(get) 그대로 드러난다.
    private CompletableFuture<MvcResult> supply(Callable<MvcResult> request, Executor executor) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return request.call();
            } catch (Exception exception) {
                throw new IllegalStateException(exception);
            }
        }, executor);
    }

    // 마지막 칸(83)이 첫 완료 보상을 받을 수 있는 상태를 만든다.
    // 소주제 51의 보상은 앞 칸에서 이미 받았으므로, 마지막 칸은 아직 보상을 받지 않은 소주제 52로 진행한다.
    private void startLastSlotWithFirstReward() throws Exception {
        jdbc.update("UPDATE tbl_action_slot SET activity_type = 'FLASHCARD', progress_id = 41 WHERE slot_id = 83");
        submit(81, key(), cards("PASS", "PASS", "PASS")).andExpect(status().isOk());
        open(82);
        submit(82, key(), cards("PASS", "PASS", "PASS")).andExpect(status().isOk());
        jdbc.update("UPDATE tbl_subject_progress SET current_subtopic_id = 52 WHERE progress_id = 41");
        jdbc.update("INSERT INTO tbl_chapter_unlock(progress_id, subtopic_id) VALUES (41, 52)");
        open(83);
        assertThat(secondSubtopicRewardGranted()).isFalse();
    }

    // 소주제 52의 카드 3장 중 한 장만 보관하는 요청 본문
    private String secondSubtopicCards() {
        return """
                {"cards":[{"cardId":"65","decision":"SAVE"},{"cardId":"66","decision":"PASS"},{"cardId":"67","decision":"PASS"}]}
                """;
    }

    // 소주제 52의 첫 완료 보상을 이미 준 것으로 기록했는지 확인한다.
    private boolean secondSubtopicRewardGranted() {
        return jdbc.queryForObject(
                "SELECT flashcard_reward_granted FROM tbl_chapter_unlock WHERE progress_id = 41 AND subtopic_id = 52", Boolean.class);
    }

    // 앞의 두 칸을 마치고 마지막 칸(83)의 카드를 연 상태를 만든다.
    // 준비 데이터의 83번은 휴식 칸이라, 플래시카드로 한 달을 끝낼 수 있도록 활동만 바꾼다.
    private void startLastSlot() throws Exception {
        jdbc.update("UPDATE tbl_action_slot SET activity_type = 'FLASHCARD', progress_id = 41 WHERE slot_id = 83");
        submit(81, key(), cards("PASS", "PASS", "PASS")).andExpect(status().isOk());
        open(82);
        submit(82, key(), cards("PASS", "PASS", "PASS")).andExpect(status().isOk());
        open(83);
    }

    // 딸과 이번 달 일정을 육성의 마지막 달인 6년 차 12월로 옮긴다.
    private void moveToFinalMonth() {
        jdbc.update("UPDATE tbl_daughter SET current_game_year = 6, current_game_month = 12 WHERE daughter_id = 11");
        jdbc.update("UPDATE tbl_month_plan SET game_year = 6, game_month = 12 WHERE month_plan_id = 71");
        jdbc.update("UPDATE tbl_emotion_assessment SET game_year = 6, game_month = 12 WHERE emotion_assessment_id = 15");
        // 다른 테스트가 남긴 엔딩 목록에 영향받지 않도록 비우고 새로 넣는다.
        jdbc.execute("TRUNCATE TABLE tbl_ending_catalog CASCADE");
        insertEndingCatalog();
    }

    // 엔딩 판정에 필요한 엔딩 10종
    private void insertEndingCatalog() {
        jdbc.update("""
                INSERT INTO tbl_ending_catalog(ending_id, ending_code, ending_name, grade_code, priority, access_code)
                VALUES (1, 'DEMON_KING', '마왕', 'S', 0, 'PAID'),
                       (2, 'QUEEN', '여왕', 'S', 1, 'PAID'),
                       (3, 'ROYAL_MAGE', '왕궁마법사', 'A', 2, 'PAID'),
                       (4, 'CHANCELLOR', '재상', 'A', 3, 'PAID'),
                       (5, 'JUDGE', '재판관', 'B', 4, 'PAID'),
                       (6, 'KNIGHT', '기사', 'C', 5, 'PAID'),
                       (7, 'WRITER', '작가', 'D', 6, 'FREE'),
                       (8, 'TUTOR', '가정교사', 'D', 7, 'FREE'),
                       (9, 'FARMER', '농부', 'E', 8, 'FREE'),
                       (10, 'UNEMPLOYED', '무직', 'F', 9, 'FREE')
                """);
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

    private String planState() {
        return jdbc.queryForObject("SELECT plan_state FROM tbl_month_plan WHERE month_plan_id = 71", String.class);
    }

    // 딸의 상태. 육성 중이면 RAISING, 엔딩이 정해지면 ENDED
    private String lifecycleState() {
        return jdbc.queryForObject("SELECT lifecycle_state FROM tbl_daughter WHERE daughter_id = 11", String.class);
    }

    // 이 딸에게 기록된 엔딩 수
    private int endingCount() {
        return number("SELECT count(*) FROM tbl_daughter_ending WHERE daughter_id = 11");
    }

    private int gameYear() {
        return number("SELECT current_game_year FROM tbl_daughter WHERE daughter_id = 11");
    }

    private int gameMonth() {
        return number("SELECT current_game_month FROM tbl_daughter WHERE daughter_id = 11");
    }

    private int knowledge() {
        return number("SELECT knowledge FROM tbl_daughter WHERE daughter_id = 11");
    }

    private int number(String sql) {
        return jdbc.queryForObject(sql, Integer.class);
    }
}
