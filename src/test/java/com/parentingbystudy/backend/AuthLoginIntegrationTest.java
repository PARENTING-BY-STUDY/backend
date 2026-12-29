package com.parentingbystudy.backend;

import com.parentingbystudy.backend.global.security.JwtTokenProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt.secret=auth-api-003-integration-test-secret-32bytes")
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, AuthLoginIntegrationTest.ClockConfiguration.class})
class AuthLoginIntegrationTest {

    private static final Instant START = Instant.parse("2026-12-22T00:00:00Z");
    private static final String PASSWORD = "Abcd1234!";
    private static final String WRONG_PASSWORD = "Wrong1234!";
    private static final String INVALID_CREDENTIALS_MESSAGE = "아이디 또는 비밀번호가 일치하지 않습니다";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper mapper;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private MutableClock clock;
    @MockitoSpyBean
    private JwtTokenProvider tokens;

    private String email;
    private long memberId;

    @BeforeEach
    void createMember() throws Exception {
        clock.set(START);
        String unique = UUID.randomUUID().toString().substring(0, 8);
        email = unique + "@example.test";
        MvcResult result = mvc.perform(post("/v1/auth/signup").contentType("application/json")
                        .content(mapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", PASSWORD,
                                "nickname", "로그인" + unique,
                                "termsAgreed", true,
                                "privacyAgreed", true))))
                .andExpect(status().isCreated()).andReturn();
        memberId = Long.parseLong(mapper.readTree(result.getResponse().getContentAsString())
                .get("memberId").stringValue());
    }

    @Test
    void loginIssuesTokenWithInitialIdleExpiryAndUpdatesLastLogin() throws Exception {
        clock.advance(Duration.ofMinutes(5));
        MvcResult result = login(email, PASSWORD).andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isString())
                .andExpect(jsonPath("$.expiresAt").value("2026-12-23T09:05:00+09:00"))
                .andReturn();
        var response = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(response.size()).isEqualTo(2);
        String token = response.get("accessToken").stringValue();
        var claims = tokens.parse(token);
        assertThat(claims.memberId()).isEqualTo(memberId);
        assertThat(claims.expired()).isFalse();
        assertThat(lastLogin()).isEqualTo(clock.instant());
        assertThat(jdbc.queryForObject("SELECT last_activity_at FROM tbl_session WHERE jti = ?",
                OffsetDateTime.class, claims.jti()).toInstant()).isEqualTo(clock.instant());
        assertThat(activeSessions()).isEqualTo(1);

        entry(token).andExpect(status().isOk())
                .andExpect(jsonPath("$.nextScreen").value("CREATE_DAUGHTER"));
    }

    @Test
    void loginAcceptsEmailWithDifferentLetterCase() throws Exception {
        login(email.toUpperCase(java.util.Locale.ROOT), PASSWORD).andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isString());
        assertThat(activeSessions()).isEqualTo(1);
        assertThat(lastLogin()).isEqualTo(START);
    }

    @Test
    void previouslyStoredMixedCaseEmailCanStillLogin() throws Exception {
        jdbc.update("UPDATE tbl_member SET email = ? WHERE member_id = ?",
                email.toUpperCase(java.util.Locale.ROOT), memberId);

        successfulLogin();
        assertThat(activeSessions()).isEqualTo(1);
    }

    @Test
    void rejectsAmbiguousPreviouslyStoredCaseCollision() throws Exception {
        long duplicateId = jdbc.queryForObject("""
                INSERT INTO tbl_member (email, nickname, joined_at, terms_agreed_at, privacy_agreed_at,
                                        free_hint_next_reset_at)
                VALUES (?, ?, ?, ?, ?, ?)
                RETURNING member_id
                """, Long.class, email.toUpperCase(java.util.Locale.ROOT),
                "중복" + UUID.randomUUID().toString().substring(0, 8),
                START.atOffset(ZoneOffset.UTC), START.atOffset(ZoneOffset.UTC),
                START.atOffset(ZoneOffset.UTC), START.plus(Duration.ofHours(24)).atOffset(ZoneOffset.UTC));
        jdbc.update("""
                INSERT INTO tbl_member_auth (member_id, password_hash, login_provider)
                SELECT ?, password_hash, login_provider FROM tbl_member_auth WHERE member_id = ?
                """, duplicateId, memberId);

        login(email, PASSWORD).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("INVALID_CREDENTIALS"));
        login(email.toUpperCase(java.util.Locale.ROOT), PASSWORD).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("INVALID_CREDENTIALS"));
        assertThat(activeSessions()).isZero();
        assertThat(failureCount()).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM tbl_session WHERE member_id = ?",
                Integer.class, duplicateId)).isZero();
    }

    @Test
    void loginReplacesOnlyThePreviousSessionAndResetsFailures() throws Exception {
        String previous = successfulLogin();
        clock.advance(Duration.ofMinutes(2));
        login(email, WRONG_PASSWORD).andExpect(status().isUnauthorized());
        assertThat(failureCount()).isEqualTo(1);
        assertThat(activeSessions()).isEqualTo(1);

        String current = successfulLogin();
        assertThat(current).isNotEqualTo(previous);
        assertThat(failureCount()).isZero();
        assertThat(lockedUntil()).isNull();
        assertThat(activeSessions()).isEqualTo(1);
        assertThat(revocationReason(previous)).isEqualTo("REPLACED");
        assertThat(jdbc.queryForObject("SELECT revoked_at FROM tbl_session WHERE jti = ?",
                OffsetDateTime.class, tokens.parse(previous).jti()).toInstant()).isEqualTo(clock.instant());
        entry(previous).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("SESSION_REPLACED"));
        entry(current).andExpect(status().isOk());
    }

    @Test
    void rejectsUnknownEmailAndWrongPasswordWithIdenticalResponse() throws Exception {
        String wrong = login(email, WRONG_PASSWORD).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("INVALID_CREDENTIALS"))
                .andExpect(jsonPath("$.message").value(INVALID_CREDENTIALS_MESSAGE))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        String unknown = login("unknown-" + email, PASSWORD).andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();
        assertThat(mapper.readTree(unknown)).isEqualTo(mapper.readTree(wrong));
        assertThat(failureCount()).isEqualTo(1);
        assertThat(lastLogin()).isNull();
        assertThat(activeSessions()).isZero();
    }

    @Test
    void socialAccountEmailDoesNotReturnSignupMethodMismatchInMvp() throws Exception {
        jdbc.update("""
                UPDATE tbl_member_auth SET login_provider = 'GOOGLE', password_hash = NULL,
                    provider_subject = ? WHERE member_id = ?
                """, UUID.randomUUID().toString(), memberId);
        login(email, PASSWORD).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("INVALID_CREDENTIALS"))
                .andExpect(jsonPath("$.message").value(INVALID_CREDENTIALS_MESSAGE));
        assertThat(failureCount()).isZero();
        assertThat(activeSessions()).isZero();
    }

    @Test
    void fifthFailureLocksForThirtySecondsUntilExactBoundary() throws Exception {
        for (int attempt = 1; attempt < 5; attempt++) {
            String submittedEmail = attempt % 2 == 0 ? email.toUpperCase(java.util.Locale.ROOT) : email;
            login(submittedEmail, WRONG_PASSWORD).andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.businessCode").value("INVALID_CREDENTIALS"));
            assertThat(failureCount()).isEqualTo(attempt);
        }
        login(email, WRONG_PASSWORD).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.businessCode").value("LOGIN_TEMPORARILY_LOCKED"))
                .andExpect(jsonPath("$.message").value("30초 후 다시 시도해 주세요."));
        assertThat(failureCount()).isEqualTo(5);
        assertThat(lockedUntil()).isEqualTo(START.plusSeconds(30));

        clock.advance(Duration.ofSeconds(29));
        login(email.toUpperCase(java.util.Locale.ROOT), PASSWORD).andExpect(status().isTooManyRequests());
        login(email, WRONG_PASSWORD).andExpect(status().isTooManyRequests());
        assertThat(failureCount()).isEqualTo(5);
        assertThat(lockedUntil()).isEqualTo(START.plusSeconds(30));
        assertThat(activeSessions()).isZero();

        clock.advance(Duration.ofSeconds(1));
        successfulLogin();
        assertThat(failureCount()).isZero();
        assertThat(lockedUntil()).isNull();
        assertThat(activeSessions()).isEqualTo(1);
    }

    @Test
    void failureAfterLockExpiryStartsNewFailureCycle() throws Exception {
        jdbc.update("UPDATE tbl_member_auth SET failure_count = 5, locked_until = ? WHERE member_id = ?",
                START.atOffset(ZoneOffset.UTC), memberId);
        login(email, WRONG_PASSWORD).andExpect(status().isUnauthorized());
        assertThat(failureCount()).isEqualTo(1);
        assertThat(lockedUntil()).isNull();
    }

    @Test
    void concurrentFailuresDoNotLoseCountsOrExtendLock() throws Exception {
        List<MvcResult> results = concurrentLogins(6, WRONG_PASSWORD);
        assertThat(results.stream().map(result -> result.getResponse().getStatus()).toList())
                .containsExactlyInAnyOrder(401, 401, 401, 401, 429, 429);
        assertThat(failureCount()).isEqualTo(5);
        assertThat(lockedUntil()).isEqualTo(START.plusSeconds(30));
        assertThat(activeSessions()).isZero();
    }

    @Test
    void concurrentSuccessfulLoginsApplyInactivityPenaltyOnceAndLeaveOneActiveSession() throws Exception {
        long gameId = insertDaughter("RAISING", 50);
        successfulLogin();
        clock.advance(Duration.ofDays(3));

        List<MvcResult> results = concurrentLogins(2, PASSWORD);
        assertThat(affection(gameId)).isEqualTo(49);
        assertThat(lastLogin()).isEqualTo(clock.instant());
        assertThat(results.stream().map(result -> result.getResponse().getStatus()).toList())
                .containsExactly(200, 200);
        List<String> accessTokens = new ArrayList<>();
        for (MvcResult result : results) {
            accessTokens.add(mapper.readTree(result.getResponse().getContentAsString())
                    .get("accessToken").stringValue());
        }
        assertThat(accessTokens.get(0)).isNotEqualTo(accessTokens.get(1));
        assertThat(activeSessions()).isEqualTo(1);
        assertThat(accessTokens.stream().map(this::revocationReason).toList())
                .containsExactlyInAnyOrder("REPLACED", null);
    }

    @Test
    void withdrawalPendingMemberCanLoginAndReceivesEntryGuidance() throws Exception {
        jdbc.update("""
                INSERT INTO tbl_withdrawal (member_id, requested_at, purge_not_before)
                VALUES (?, ?, ?)
                """, memberId, START.atOffset(ZoneOffset.UTC),
                START.plus(Duration.ofDays(7)).atOffset(ZoneOffset.UTC));
        String token = successfulLogin();
        assertThat(activeSessions()).isEqualTo(1);
        entry(token).andExpect(status().isOk())
                .andExpect(jsonPath("$.nextScreen").value("WITHDRAWAL_PENDING"))
                .andExpect(jsonPath("$.deleteScheduledAt").isString());
    }

    @Test
    void failedTokenIssuanceRollsBackInactivityPenaltyAndSessionReplacement() throws Exception {
        long gameId = insertDaughter("RAISING", 50);
        String previous = successfulLogin();
        login(email, WRONG_PASSWORD).andExpect(status().isUnauthorized());
        clock.advance(Duration.ofDays(3));
        doThrow(new IllegalStateException("토큰 발급 실패 테스트"))
                .when(tokens).issue(eq(memberId), any(UUID.class), any(Instant.class));

        login(email, PASSWORD).andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.businessCode").value("INTERNAL_SERVER_ERROR"))
                .andExpect(jsonPath("$.message").value("서버 내부 오류가 발생했습니다."));
        assertThat(lastLogin()).isEqualTo(START);
        assertThat(failureCount()).isEqualTo(1);
        assertThat(activeSessions()).isEqualTo(1);
        assertThat(revocationReason(previous)).isNull();
        assertThat(affection(gameId)).isEqualTo(50);
    }

    @ParameterizedTest
    @CsvSource({"208800,50", "259199,50", "259200,49", "345600,48", "1728000,35"})
    void appliesPenaltyForWholeDaysFromTheThirdDayUpToFifteen(long inactiveSeconds, int expectedAffection)
            throws Exception {
        long gameId = insertDaughter("RAISING", 50);
        successfulLogin();
        clock.advance(Duration.ofSeconds(inactiveSeconds));

        successfulLogin();
        assertThat(affection(gameId)).isEqualTo(expectedAffection);
        assertThat(lastLogin()).isEqualTo(clock.instant());

        successfulLogin();
        assertThat(affection(gameId)).isEqualTo(expectedAffection);
    }

    @ParameterizedTest
    @CsvSource({"80,50", "81,49"})
    void usesMoreRecentActivityFromThePreviousSessionEvenAfterLogout(long hoursAfterLogin, int expectedAffection)
            throws Exception {
        long gameId = insertDaughter("RAISING", 50);
        String token = successfulLogin();
        clock.advance(Duration.ofHours(9));
        entry(token).andExpect(status().isOk());
        assertThat(lastLogin()).isEqualTo(START);
        mvc.perform(post("/v1/auth/logout").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk());

        clock.set(START.plus(Duration.ofHours(hoursAfterLogin)));
        successfulLogin();
        assertThat(affection(gameId)).isEqualTo(expectedAffection);
    }

    @Test
    void usesLastLoginWhenMoreRecentThanSessionActivity() throws Exception {
        long gameId = insertDaughter("RAISING", 50);
        successfulLogin();
        Instant laterLogin = START.plus(Duration.ofHours(10));
        jdbc.update("UPDATE tbl_member SET last_login_at = ? WHERE member_id = ?",
                laterLogin.atOffset(ZoneOffset.UTC), memberId);

        clock.advance(Duration.ofHours(81));
        successfulLogin();
        assertThat(affection(gameId)).isEqualTo(50);
    }

    @Test
    void appliesPenaltyWithoutAPreviousSessionWhenALastLoginExists() throws Exception {
        long gameId = insertDaughter("RAISING", 50);
        jdbc.update("UPDATE tbl_member SET last_login_at = ? WHERE member_id = ?",
                START.atOffset(ZoneOffset.UTC), memberId);

        clock.advance(Duration.ofDays(3));
        successfulLogin();
        assertThat(affection(gameId)).isEqualTo(49);
    }

    @Test
    void appliesPenaltyDuringRunawayWithoutChangingStressOrEmotionHistory() throws Exception {
        long gameId = insertDaughter("RUNAWAY", 2);
        jdbc.update("""
                INSERT INTO tbl_emotion_assessment (daughter_id, emotion_code, assessed_at, game_year, game_month)
                VALUES (?, 'NEUTRAL', ?, 1, 1)
                """, gameId, START.atOffset(ZoneOffset.UTC));
        successfulLogin();
        clock.advance(Duration.ofDays(8));

        successfulLogin();
        assertThat(affection(gameId)).isZero();
        assertThat(jdbc.queryForObject("SELECT stress FROM tbl_daughter WHERE daughter_id = ?", Integer.class, gameId))
                .isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT lifecycle_state FROM tbl_daughter WHERE daughter_id = ?", String.class, gameId))
                .isEqualTo("RUNAWAY");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM tbl_emotion_assessment WHERE daughter_id = ?",
                Integer.class, gameId)).isOne();
    }

    @Test
    void skipsFirstLoginFailedLoginAndEndedDaughter() throws Exception {
        long gameId = insertDaughter("RAISING", 50);
        clock.advance(Duration.ofDays(20));
        assertThat(lastLogin()).isNull();

        successfulLogin();
        assertThat(affection(gameId)).isEqualTo(50);
        Instant previousLogin = clock.instant();

        clock.advance(Duration.ofDays(5));
        login(email, WRONG_PASSWORD).andExpect(status().isUnauthorized());
        assertThat(affection(gameId)).isEqualTo(50);
        assertThat(lastLogin()).isEqualTo(previousLogin);

        jdbc.update("UPDATE tbl_daughter SET lifecycle_state = 'ENDED' WHERE daughter_id = ?", gameId);
        successfulLogin();
        assertThat(affection(gameId)).isEqualTo(50);
        assertThat(lastLogin()).isEqualTo(clock.instant());
    }

    @ParameterizedTest
    @MethodSource("invalidFields")
    void invalidInputsReturnFieldErrorsWithoutCountingFailure(String field, Object value) throws Exception {
        Map<String, Object> request = new HashMap<>(Map.of("email", email, "password", PASSWORD));
        request.put(field, value);
        submit(request).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[*].field", hasItem(field)));
        assertThat(failureCount()).isZero();
        assertThat(activeSessions()).isZero();
    }

    static Stream<Arguments> invalidFields() {
        return Stream.of(
                Arguments.of("email", null),
                Arguments.of("email", ""),
                Arguments.of("email", "invalid-email"),
                Arguments.of("email", 123),
                Arguments.of("password", null),
                Arguments.of("password", ""),
                Arguments.of("password", 12345678),
                Arguments.of("password", "Ab1!"),
                Arguments.of("password", "abcdefgh")
        );
    }

    @Test
    void malformedRequestReturnsCommonInputError() throws Exception {
        mvc.perform(post("/v1/auth/login").contentType("application/json").content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("body"));
    }

    private ResultActions login(String targetEmail, String password) throws Exception {
        return submit(Map.of("email", targetEmail, "password", password));
    }

    private ResultActions submit(Map<String, Object> request) throws Exception {
        return mvc.perform(post("/v1/auth/login").contentType("application/json")
                .content(mapper.writeValueAsString(request)));
    }

    private String successfulLogin() throws Exception {
        MvcResult result = login(email, PASSWORD).andExpect(status().isOk()).andReturn();
        return mapper.readTree(result.getResponse().getContentAsString()).get("accessToken").stringValue();
    }

    private ResultActions entry(String token) throws Exception {
        return mvc.perform(get("/v1/members/me/entry").header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private List<MvcResult> concurrentLogins(int requests, String password) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(requests)) {
            var futures = new ArrayList<java.util.concurrent.Future<MvcResult>>();
            for (int i = 0; i < requests; i++) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return login(email, password).andReturn();
                }));
            }
            start.countDown();
            List<MvcResult> results = new ArrayList<>();
            for (var future : futures) {
                results.add(future.get(30, TimeUnit.SECONDS));
            }
            return results;
        }
    }

    private long insertDaughter(String lifecycleState, int affection) {
        return jdbc.queryForObject("""
                INSERT INTO tbl_daughter (member_id, daughter_name, birth_month, birth_day,
                                          lifecycle_state, affection, stress)
                VALUES (?, '테스트', 1, 1, ?, ?, ?)
                RETURNING daughter_id
                """, Long.class, memberId, lifecycleState, affection, lifecycleState.equals("RUNAWAY") ? 200 : 0);
    }

    private int affection(long gameId) {
        return jdbc.queryForObject("SELECT affection FROM tbl_daughter WHERE daughter_id = ?", Integer.class, gameId);
    }

    private int failureCount() {
        return jdbc.queryForObject("SELECT failure_count FROM tbl_member_auth WHERE member_id = ?",
                Integer.class, memberId);
    }

    private Instant lockedUntil() {
        OffsetDateTime locked = jdbc.queryForObject("SELECT locked_until FROM tbl_member_auth WHERE member_id = ?",
                OffsetDateTime.class, memberId);
        return locked == null ? null : locked.toInstant();
    }

    private Instant lastLogin() {
        OffsetDateTime login = jdbc.queryForObject("SELECT last_login_at FROM tbl_member WHERE member_id = ?",
                OffsetDateTime.class, memberId);
        return login == null ? null : login.toInstant();
    }

    private int activeSessions() {
        return jdbc.queryForObject("SELECT count(*) FROM tbl_session WHERE member_id = ? AND revoked_at IS NULL",
                Integer.class, memberId);
    }

    private String revocationReason(String token) {
        return jdbc.queryForObject("SELECT revoked_reason FROM tbl_session WHERE jti = ?",
                String.class, tokens.parse(token).jti());
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ClockConfiguration {

        @Bean
        @Primary
        MutableClock loginClock() {
            return new MutableClock();
        }
    }

    static class MutableClock extends Clock {

        private final AtomicReference<Instant> instant = new AtomicReference<>(START);

        void set(Instant now) {
            instant.set(now);
        }

        void advance(Duration duration) {
            instant.updateAndGet(now -> now.plus(duration));
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return Clock.fixed(instant(), zone);
        }

        @Override
        public Instant instant() {
            return instant.get();
        }
    }
}
