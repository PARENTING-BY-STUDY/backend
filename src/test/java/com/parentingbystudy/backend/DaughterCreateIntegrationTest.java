package com.parentingbystudy.backend;

import com.jayway.jsonpath.JsonPath;
import com.parentingbystudy.backend.auth.service.SessionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt.secret=chr-api-002-integration-test-secret-32bytes")
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, DaughterCreateIntegrationTest.ClockConfiguration.class})
@Sql("/chr002-data.sql")
class DaughterCreateIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-18T00:00:00Z");
    private static final String VALID_REQUEST = """
            {"name":"하나","birthMonth":12,"birthDay":7}
            """;

    @Autowired
    private MockMvc mvc;
    @Autowired
    private SessionService sessions;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ObjectMapper mapper;

    @Test
    void createsDaughterWithInitialStateAndDoesNotAwardGold() throws Exception {
        MvcResult result = mvc.perform(create(sessions.issue(101L), key(), VALID_REQUEST))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.gameId").isString())
                .andExpect(jsonPath("$.year").value(1))
                .andExpect(jsonPath("$.month").value(1))
                .andExpect(jsonPath("$.daughter.name").value("하나"))
                .andExpect(jsonPath("$.daughter.birthMonth").value(12))
                .andExpect(jsonPath("$.daughter.birthDay").value(7))
                .andExpect(jsonPath("$.daughter.age").value(12))
                .andExpect(jsonPath("$.daughter.appearanceStage").value(1))
                .andExpect(jsonPath("$.stats.affection").value(50))
                .andExpect(jsonPath("$.stats.knowledge").value(0))
                .andExpect(jsonPath("$.stats.logic").value(0))
                .andExpect(jsonPath("$.stats.agility").value(0))
                .andExpect(jsonPath("$.stats.sensitivity").value(0))
                .andExpect(jsonPath("$.stats.stress").value(0))
                .andReturn();

        String gameId = JsonPath.read(result.getResponse().getContentAsString(), "$.gameId");
        assertThat(jdbc.queryForMap("""
                SELECT member_id, daughter_name, birth_month, birth_day, lifecycle_state,
                       current_game_year, current_game_month, affection, knowledge, logic, agility, sensitivity, stress
                FROM tbl_daughter WHERE daughter_id = ?
                """, Long.parseLong(gameId))).containsEntry("member_id", 101L)
                .containsEntry("daughter_name", "하나")
                .containsEntry("lifecycle_state", "RAISING")
                .containsEntry("birth_month", 12)
                .containsEntry("birth_day", 7)
                .containsEntry("current_game_year", 1)
                .containsEntry("current_game_month", 1)
                .containsEntry("affection", 50)
                .containsEntry("knowledge", 0)
                .containsEntry("logic", 0)
                .containsEntry("agility", 0)
                .containsEntry("sensitivity", 0)
                .containsEntry("stress", 0);
        assertThat(jdbc.queryForObject("SELECT began_at FROM tbl_daughter WHERE daughter_id = ?",
                java.time.OffsetDateTime.class, Long.parseLong(gameId)).toInstant()).isEqualTo(NOW);
        assertThat(jdbc.queryForList("SELECT emotion_code FROM tbl_emotion_assessment WHERE daughter_id = ?",
                String.class, Long.parseLong(gameId))).containsExactly("NEUTRAL");
        assertThat(jdbc.queryForObject("SELECT assessed_at FROM tbl_emotion_assessment WHERE daughter_id = ?",
                java.time.OffsetDateTime.class, Long.parseLong(gameId)).toInstant()).isEqualTo(NOW);
        assertThat(jdbc.queryForObject("SELECT game_year FROM tbl_emotion_assessment WHERE daughter_id = ?",
                Integer.class, Long.parseLong(gameId))).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT game_month FROM tbl_emotion_assessment WHERE daughter_id = ?",
                Integer.class, Long.parseLong(gameId))).isEqualTo(1);
        assertThat(gold(101L)).isEqualTo(345);
        assertThat(activeDaughters(101L)).isEqualTo(1);
    }

    @Test
    void sameKeyReplaysOriginalResponseAndDifferentInputConflicts() throws Exception {
        String token = sessions.issue(101L);
        String key = key();
        MvcResult first = mvc.perform(create(token, key, VALID_REQUEST)).andExpect(status().isCreated()).andReturn();

        MvcResult replay = mvc.perform(create(token, key, """
                        {"birthDay":7,"name":"하나","birthMonth":12}
                        """))
                .andExpect(status().isCreated()).andReturn();
        assertThat(mapper.readTree(replay.getResponse().getContentAsString()))
                .isEqualTo(mapper.readTree(first.getResponse().getContentAsString()));
        mvc.perform(create(token, key, """
                        {"name":"다른이름","birthMonth":12,"birthDay":7}
                        """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("IDEMPOTENCY_KEY_REUSED"));
        assertThat(activeDaughters(101L)).isEqualTo(1);
        String gameId = JsonPath.read(first.getResponse().getContentAsString(), "$.gameId");
        assertThat(jdbc.queryForList("SELECT emotion_code FROM tbl_emotion_assessment WHERE daughter_id = ?",
                String.class, Long.parseLong(gameId))).containsExactly("NEUTRAL");
        assertThat(storedKey(101L, key)).isTrue();
    }

    @ParameterizedTest
    @MethodSource("membersWithActiveDaughter")
    void activeOrRunawayDaughterPreventsCreation(long memberId) throws Exception {
        String key = key();
        mvc.perform(create(sessions.issue(memberId), key, VALID_REQUEST))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("GAME_ALREADY_EXISTS"));
        assertThat(activeDaughters(memberId)).isEqualTo(1);
        assertThat(storedKey(memberId, key)).isFalse();
    }

    private static Stream<Long> membersWithActiveDaughter() {
        return Stream.of(102L, 103L);
    }

    @ParameterizedTest
    @MethodSource("membersWithoutActiveSubscription")
    void freeOrExpiredSubscriberWithEndingCannotCreateDaughter(long memberId) throws Exception {
        String key = key();
        mvc.perform(create(sessions.issue(memberId), key, VALID_REQUEST))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode").value("NEW_DAUGHTER_SUBSCRIPTION_REQUIRED"));
        assertThat(activeDaughters(memberId)).isZero();
        assertThat(storedKey(memberId, key)).isFalse();
    }

    private static Stream<Long> membersWithoutActiveSubscription() {
        return Stream.of(104L, 106L);
    }

    @Test
    void paidMemberCanCreateAfterEndingAndKeepsExistingLearningProgressAndGold() throws Exception {
        mvc.perform(create(sessions.issue(105L), key(), VALID_REQUEST))
                .andExpect(status().isCreated());
        assertThat(activeDaughters(105L)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT lifecycle_state FROM tbl_daughter WHERE daughter_id = 205",
                String.class)).isEqualTo("ENDED");
        assertThat(jdbc.queryForObject("SELECT current_subtopic_id FROM tbl_subject_progress WHERE progress_id = 105",
                Long.class)).isEqualTo(105L);
        assertThat(jdbc.queryForObject("""
                SELECT flashcard_reward_granted FROM tbl_chapter_unlock WHERE progress_id = 105 AND subtopic_id = 105
                """, Boolean.class)).isTrue();
        assertThat(gold(105L)).isEqualTo(777);
    }

    @Test
    void freeMemberCanCreateAfterResetWithoutReceivingSignupGoldAgain() throws Exception {
        mvc.perform(create(sessions.issue(107L), key(), VALID_REQUEST)).andExpect(status().isCreated());
        assertThat(activeDaughters(107L)).isEqualTo(1);
        assertThat(gold(107L)).isEqualTo(520);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM tbl_daughter_reset WHERE member_id = 107",
                Integer.class)).isEqualTo(1);
    }

    @Test
    void acceptsEightCharacterNameAndLeapDay() throws Exception {
        mvc.perform(create(sessions.issue(101L), key(), """
                        {"name":"가나다라마바사아","birthMonth":2,"birthDay":29}
                        """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.daughter.name").value("가나다라마바사아"))
                .andExpect(jsonPath("$.daughter.birthDay").value(29));
    }

    @ParameterizedTest
    @MethodSource("invalidRequests")
    void invalidInputReturnsFieldErrorsAndDoesNotCreate(String body, String field) throws Exception {
        String key = key();
        mvc.perform(create(sessions.issue(101L), key, body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[*].field").value(org.hamcrest.Matchers.hasItem(field)));
        assertThat(activeDaughters(101L)).isZero();
        assertThat(storedKey(101L, key)).isFalse();
    }

    private static Stream<Arguments> invalidRequests() {
        return Stream.of(
                Arguments.of("{\"birthMonth\":12,\"birthDay\":7}", "name"),
                Arguments.of("{\"name\":\"\",\"birthMonth\":12,\"birthDay\":7}", "name"),
                Arguments.of("{\"name\":\"가나다라마바사아자\",\"birthMonth\":12,\"birthDay\":7}", "name"),
                Arguments.of("{\"name\":\"하 나\",\"birthMonth\":12,\"birthDay\":7}", "name"),
                Arguments.of("{\"name\":\" 하나\",\"birthMonth\":12,\"birthDay\":7}", "name"),
                Arguments.of("{\"name\":\"하나 \",\"birthMonth\":12,\"birthDay\":7}", "name"),
                Arguments.of("{\"name\":\"하나\\t\",\"birthMonth\":12,\"birthDay\":7}", "name"),
                Arguments.of("{\"name\":\"하나\",\"birthDay\":7}", "birthMonth"),
                Arguments.of("{\"name\":\"하나\",\"birthMonth\":13,\"birthDay\":7}", "birthMonth"),
                Arguments.of("{\"name\":\"하나\",\"birthMonth\":0,\"birthDay\":7}", "birthMonth"),
                Arguments.of("{\"name\":\"하나\",\"birthMonth\":12}", "birthDay"),
                Arguments.of("{\"name\":\"하나\",\"birthMonth\":12,\"birthDay\":0}", "birthDay"),
                Arguments.of("{\"name\":\"하나\",\"birthMonth\":12,\"birthDay\":32}", "birthDay"),
                Arguments.of("{\"name\":\"하나\",\"birthMonth\":2,\"birthDay\":30}", "birthDay"),
                Arguments.of("{\"name\":\"하나\",\"birthMonth\":4,\"birthDay\":31}", "birthDay"),
                Arguments.of("{\"name\":\"하나\",\"birthMonth\":\"wrong\",\"birthDay\":7}", "body"),
                Arguments.of("{\"name\":123,\"birthMonth\":12,\"birthDay\":7}", "body"),
                Arguments.of("{\"name\":\"하나\",\"birthMonth\":12.5,\"birthDay\":7}", "body"),
                Arguments.of("{\"name\":\"하나\",\"birthMonth\":12,\"birthDay\":\"7\"}", "body")
        );
    }

    @Test
    void authAndRequiredIdempotencyKeyAreValidated() throws Exception {
        mvc.perform(post("/v1/games").contentType(MediaType.APPLICATION_JSON).content(VALID_REQUEST)
                        .header("Idempotency-Key", key()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("AUTHENTICATION_REQUIRED"));
        mvc.perform(create("invalid", key(), VALID_REQUEST))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("AUTH_TOKEN_INVALID"));

        String token = sessions.issue(101L);
        mvc.perform(post("/v1/games").contentType(MediaType.APPLICATION_JSON).content(VALID_REQUEST)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"));
        mvc.perform(create(token, "invalid-key", VALID_REQUEST))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"));
        assertThat(activeDaughters(101L)).isZero();
    }

    @Test
    void differentKeysForSameMemberCannotCreateTwoDaughtersConcurrently() throws Exception {
        String token = sessions.issue(101L);
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> {
                start.await();
                return mvc.perform(create(token, key(), VALID_REQUEST)).andReturn();
            });
            var second = executor.submit(() -> {
                start.await();
                return mvc.perform(create(token, key(), VALID_REQUEST)).andReturn();
            });
            start.countDown();
            MvcResult firstResult = first.get(15, TimeUnit.SECONDS);
            MvcResult secondResult = second.get(15, TimeUnit.SECONDS);
            assertThat(List.of(firstResult.getResponse().getStatus(), secondResult.getResponse().getStatus()))
                    .containsExactlyInAnyOrder(201, 409);
            MvcResult conflict = firstResult.getResponse().getStatus() == 409 ? firstResult : secondResult;
            assertThat((String) JsonPath.read(conflict.getResponse().getContentAsString(), "$.businessCode"))
                    .isEqualTo("GAME_ALREADY_EXISTS");
        }

        assertThat(activeDaughters(101L)).isEqualTo(1);
    }

    @Test
    void sameKeyCanBeUsedByDifferentMembersIndependently() throws Exception {
        String key = key();
        mvc.perform(create(sessions.issue(101L), key, VALID_REQUEST)).andExpect(status().isCreated());
        mvc.perform(create(sessions.issue(107L), key, VALID_REQUEST)).andExpect(status().isCreated());
        assertThat(activeDaughters(101L)).isEqualTo(1);
        assertThat(activeDaughters(107L)).isEqualTo(1);
    }

    private MockHttpServletRequestBuilder create(String token, String key, String body) {
        return post("/v1/games")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private String key() {
        return UUID.randomUUID().toString();
    }

    private int activeDaughters(long memberId) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM tbl_daughter WHERE member_id = ? AND lifecycle_state IN ('RAISING', 'RUNAWAY')
                """, Integer.class, memberId);
    }

    private int gold(long memberId) {
        return jdbc.queryForObject("SELECT gold_balance FROM tbl_member WHERE member_id = ?", Integer.class, memberId);
    }

    private boolean storedKey(long memberId, String key) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT jsonb_exists(idempotency_records, ?) FROM tbl_member WHERE member_id = ?
                """, Boolean.class, key, memberId));
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ClockConfiguration {

        @Bean
        @Primary
        Clock testClock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }
    }
}
