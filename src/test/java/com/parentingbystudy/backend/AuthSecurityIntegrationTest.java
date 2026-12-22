package com.parentingbystudy.backend;

import com.parentingbystudy.backend.auth.entity.SessionRevocationReason;
import com.parentingbystudy.backend.auth.service.SessionService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import com.parentingbystudy.backend.global.security.JwtTokenProvider;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "app.jwt.secret=auth-api-007-integration-test-secret-32bytes",
        "app.ai.service-token=test-service-token",
        "app.debug.enabled=true",
        "app.debug.admin-emails=admin@example.com",
        "app.cors.allowed-origins=http://localhost:5173"
})
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, AuthSecurityIntegrationTest.ClockConfiguration.class,
        AuthSecurityIntegrationTest.ProbeController.class})
@Sql("/auth007-data.sql")
class AuthSecurityIntegrationTest {

    private static final Instant START = Instant.parse("2026-12-18T00:00:00Z");
    private static final String OPERATION = "POST /v1/games/11/test-action";

    @Autowired
    private SessionService sessions;
    @Autowired
    private JwtTokenProvider tokens;
    @Autowired
    private ResourceAccessService access;
    @Autowired
    private IdempotencyService idempotency;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private MutableClock clock;
    @Autowired
    private MockMvc mvc;
    @Autowired
    private ProbeController probe;

    @BeforeEach
    void resetClock() {
        clock.set(START);
        probe.processing = new CountDownLatch(1);
        probe.release = new CountDownLatch(1);
    }

    @Test
    void validSessionExtendsIdleTimeoutOnEveryActivity() {
        String token = sessions.issue(1L);
        clock.advance(Duration.ofHours(23));
        assertThat(sessions.authenticate(token).principal().memberId()).isEqualTo(1L);
        assertThat(sessions.authenticate(token).principal().getName()).isEqualTo("1");
        clock.advance(Duration.ofHours(23));
        assertThat(sessions.authenticate(token).principal().memberId()).isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT last_activity_at FROM tbl_session WHERE member_id=1",
                java.time.OffsetDateTime.class).toInstant()).isEqualTo(clock.instant());
    }

    @Test
    void expiresIdleSessionAndPersistsRevocation() {
        String token = sessions.issue(1L);
        clock.advance(Duration.ofHours(24));
        assertCode(() -> sessions.authenticate(token), ErrorCode.AUTH_TOKEN_EXPIRED);
        assertThat(reason(token)).isEqualTo("EXPIRED");
    }

    @Test
    void absoluteExpiryDoesNotCreateNewSession() {
        String token = sessions.issue(1L);
        clock.advance(Duration.ofDays(31));
        jdbc.update("UPDATE tbl_session SET last_activity_at = ? WHERE jti = ?",
                clock.instant().atOffset(ZoneOffset.UTC), tokenId(token));
        assertCode(() -> sessions.authenticate(token), ErrorCode.AUTH_TOKEN_EXPIRED);
        assertThat(reason(token)).isEqualTo("EXPIRED");
    }

    @Test
    void newLoginReplacesPreviousSession() {
        String oldToken = sessions.issue(1L);
        clock.advance(Duration.ofMinutes(2));
        String current = sessions.issue(1L);
        assertCode(() -> sessions.authenticate(oldToken), ErrorCode.SESSION_REPLACED);
        assertThat(sessions.authenticate(current).principal().memberId()).isEqualTo(1L);
        assertThat(reason(oldToken)).isEqualTo("REPLACED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM tbl_session WHERE member_id=1 AND revoked_at IS NULL",
                Integer.class)).isEqualTo(1);
    }

    @Test
    void rejectsUnknownJtiAndWrongOwner() {
        String unknown = tokens.issue(1L, UUID.randomUUID(), START);
        assertCode(() -> sessions.authenticate(unknown), ErrorCode.AUTH_TOKEN_INVALID);
        String real = sessions.issue(1L);
        String wrongOwner = tokens.issue(2L, tokenId(real), START);
        assertCode(() -> sessions.authenticate(wrongOwner), ErrorCode.AUTH_TOKEN_INVALID);
    }

    @Test
    void logoutRevokesOnlySpecifiedActiveSession() {
        String old = sessions.issue(1L);
        String current = sessions.issue(1L);
        sessions.logout(old);
        sessions.logout("invalid");
        sessions.logout(null);
        assertThat(reason(old)).isEqualTo("REPLACED");
        assertThat(sessions.authenticate(current).principal().memberId()).isEqualTo(1L);

        sessions.logout(current);
        sessions.logout(current);
        assertThat(reason(current)).isEqualTo("LOGOUT");
        assertCode(() -> sessions.authenticate(current), ErrorCode.AUTH_TOKEN_EXPIRED);
    }

    @Test
    void otherRevocationReasonsUseExpiredResponse() {
        for (SessionRevocationReason reason : new SessionRevocationReason[]{
                SessionRevocationReason.PASSWORD_RESET, SessionRevocationReason.WITHDRAWAL}) {
            String token = sessions.issue(1L);
            sessions.revokeAll(1L, reason);
            assertThat(reason(token)).isEqualTo(reason.name());
            assertCode(() -> sessions.authenticate(token), ErrorCode.AUTH_TOKEN_EXPIRED);
        }
    }

    @Test
    void mvcDistinguishesFourAuthenticationErrors() throws Exception {
        mvc.perform(get("/v1/test/protected"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("AUTHENTICATION_REQUIRED"));
        mvc.perform(bearer(get("/v1/test/protected"), "invalid"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("AUTH_TOKEN_INVALID"));

        String old = sessions.issue(1L);
        String current = sessions.issue(1L);
        mvc.perform(bearer(get("/v1/test/protected"), old))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("SESSION_REPLACED"));
        mvc.perform(bearer(get("/v1/test/protected"), current))
                .andExpect(status().isOk()).andExpect(jsonPath("$.memberId").value(1));
        sessions.logout(current);
        mvc.perform(bearer(get("/v1/test/protected"), current))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("AUTH_TOKEN_EXPIRED"));
    }

    @Test
    void publicAndLogoutRequestsDoNotRequireUserAuthentication() throws Exception {
        mvc.perform(bearer(post("/v1/auth/signup"), "invalid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("SIGNUP_INPUT_INVALID"));
        mvc.perform(post("/v1/auth/logout")).andExpect(status().isOk());
        mvc.perform(bearer(post("/v1/auth/logout"), "invalid")).andExpect(status().isOk());
        String old = sessions.issue(1L);
        String current = sessions.issue(1L);
        mvc.perform(bearer(post("/v1/auth/logout"), old)).andExpect(status().isOk());
        assertThat(sessions.authenticate(current).principal().memberId()).isEqualTo(1L);
    }

    @Test
    void logoutEndpointRevokesCurrentSessionAndPreservesOtherSessions() throws Exception {
        String old = sessions.issue(1L);
        String current = sessions.issue(1L);
        String other = sessions.issue(2L);
        Instant replacedAt = revokedAt(old);
        clock.advance(Duration.ofMinutes(5));

        mvc.perform(bearer(post("/v1/auth/logout"), old))
                .andExpect(status().isOk()).andExpect(content().string(""));
        assertThat(reason(old)).isEqualTo("REPLACED");
        assertThat(revokedAt(old)).isEqualTo(replacedAt);
        assertThat(reason(current)).isNull();

        mvc.perform(bearer(post("/v1/auth/logout"), current))
                .andExpect(status().isOk()).andExpect(content().string(""));
        assertThat(reason(current)).isEqualTo("LOGOUT");
        Instant loggedOutAt = revokedAt(current);
        assertThat(loggedOutAt).isEqualTo(clock.instant());
        assertThat(reason(other)).isNull();

        clock.advance(Duration.ofMinutes(1));
        mvc.perform(bearer(post("/v1/auth/logout"), current))
                .andExpect(status().isOk()).andExpect(content().string(""));
        assertThat(revokedAt(current)).isEqualTo(loggedOutAt);
        mvc.perform(bearer(get("/v1/test/protected"), current))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("AUTH_TOKEN_EXPIRED"));
        mvc.perform(bearer(get("/v1/test/protected"), other))
                .andExpect(status().isOk());
    }

    @Test
    void logoutEndpointAcceptsExpiredTokensAndPreservesExistingRevocation() throws Exception {
        String idle = sessions.issue(1L);
        clock.advance(Duration.ofHours(24));
        assertCode(() -> sessions.authenticate(idle), ErrorCode.AUTH_TOKEN_EXPIRED);
        Instant expiredAt = revokedAt(idle);

        String absolute = sessions.issue(2L);
        clock.advance(Duration.ofDays(31));
        mvc.perform(bearer(post("/v1/auth/logout"), absolute))
                .andExpect(status().isOk()).andExpect(content().string(""));
        assertThat(reason(absolute)).isEqualTo("LOGOUT");
        assertThat(revokedAt(absolute)).isEqualTo(clock.instant());

        mvc.perform(bearer(post("/v1/auth/logout"), idle))
                .andExpect(status().isOk()).andExpect(content().string(""));
        assertThat(reason(idle)).isEqualTo("EXPIRED");
        assertThat(revokedAt(idle)).isEqualTo(expiredAt);
    }

    @Test
    void logoutEndpointIgnoresMissingMalformedAndUnmatchedTokens() throws Exception {
        String current = sessions.issue(1L);
        String unknown = tokens.issue(1L, UUID.randomUUID(), START);
        String wrongOwner = tokens.issue(2L, tokenId(current), START);
        JwtTokenProvider otherSigner = new JwtTokenProvider(
                "different-signing-key-for-test-32bytes", Duration.ofDays(30), clock);
        String badSignature = otherSigner.issue(1L, tokenId(current), START);

        mvc.perform(post("/v1/auth/logout"))
                .andExpect(status().isOk()).andExpect(content().string(""));
        mvc.perform(post("/v1/auth/logout").header(HttpHeaders.AUTHORIZATION, "Basic invalid"))
                .andExpect(status().isOk()).andExpect(content().string(""));
        for (String token : new String[]{unknown, wrongOwner, badSignature}) {
            mvc.perform(bearer(post("/v1/auth/logout"), token))
                    .andExpect(status().isOk()).andExpect(content().string(""));
        }
        assertThat(reason(current)).isNull();
        mvc.perform(bearer(get("/v1/test/protected"), current))
                .andExpect(status().isOk());
    }


    @Test
    void serviceTokenIsSeparateFromUserJwt() throws Exception {
        mvc.perform(post("/internal/v1/ai-callbacks/document-processing"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.businessCode").value("SERVICE_AUTH_FAILED"));
        mvc.perform(bearer(post("/internal/v1/ai-callbacks/document-processing"), sessions.issue(1L)))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.businessCode").value("SERVICE_AUTH_FAILED"));
        mvc.perform(bearer(post("/internal/v1/ai-callbacks/document-processing"), "test-service-token"))
                .andExpect(status().isOk());
        mvc.perform(bearer(get("/v1/test/protected"), "test-service-token"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.businessCode").value("AUTH_TOKEN_INVALID"));
    }

    @Test
    void checksResourceOwnershipAndMissingIds() throws Exception {
        String token = sessions.issue(1L);
        mvc.perform(bearer(get("/v1/games/11"), token)).andExpect(status().isOk());
        mvc.perform(bearer(get("/v1/games/22"), token)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode").value("GAME_ACCESS_DENIED"));
        mvc.perform(bearer(get("/v1/games/999"), token)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode").value("GAME_NOT_FOUND"));
        mvc.perform(bearer(get("/v1/documents/22"), token)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode").value("DOCUMENT_ACCESS_DENIED"));
        mvc.perform(bearer(get("/v1/documents/13"), token)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode").value("DOCUMENT_NOT_FOUND"));
    }

    @Test
    void developerAccessIsLimitedToAdminAndOwnGame() throws Exception {
        String admin = sessions.issue(1L);
        String user = sessions.issue(2L);
        String key = UUID.randomUUID().toString();
        mvc.perform(bearer(put("/v1/debug/games/11/stats"), admin).header("Idempotency-Key", key))
                .andExpect(status().isOk());
        mvc.perform(bearer(put("/v1/debug/games/22/stats"), admin).header("Idempotency-Key", key))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.businessCode").value("GAME_ACCESS_DENIED"));
        mvc.perform(bearer(put("/v1/debug/games/22/stats"), user).header("Idempotency-Key", key))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.businessCode").value("DEVELOPER_ONLY"));
        mvc.perform(bearer(put("/v1/debug/games/11/stats"), admin))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"));
    }

    @Test
    void pendingWithdrawalAllowsEntryAndLogoutOnlyAmongProtectedProbes() throws Exception {
        jdbc.update("""
                INSERT INTO tbl_withdrawal (member_id, requested_at, purge_not_before)
                VALUES (1, ?, ?)
                """, START.atOffset(ZoneOffset.UTC), START.plus(Duration.ofDays(7)).atOffset(ZoneOffset.UTC));
        String token = sessions.issue(1L);
        mvc.perform(bearer(get("/v1/members/me/entry"), token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextScreen").value("WITHDRAWAL_PENDING"));
        mvc.perform(bearer(get("/v1/test/protected"), token)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("WITHDRAWAL_PENDING"));
        mvc.perform(bearer(post("/v1/auth/logout"), token)).andExpect(status().isOk());
    }

    @Test
    void checksSubscriptionAndArchivedResources() {
        access.requireSubscription(1L);
        assertCode(() -> access.requireSubscription(2L), ErrorCode.SUBSCRIPTION_REQUIRED);
        access.requireArchivedNote(1L, 11L);
        assertCode(() -> access.requireArchivedNote(2L, 11L), ErrorCode.ARCHIVED_NOTE_ACCESS_DENIED);
        access.requireSavedCard(1L, 11L);
        assertCode(() -> access.requireSavedCard(2L, 11L), ErrorCode.FLASHCARD_ACCESS_DENIED);
        assertCode(() -> access.requireUsableDocument(1L, 12L), ErrorCode.SUBSCRIPTION_REQUIRED);
    }

    @Test
    void idempotentSameInputReplaysFirstStatusAndBody() {
        String key = UUID.randomUUID().toString();
        Map<String, Integer> first = new LinkedHashMap<>();
        first.put("a", 1);
        first.put("b", 2);
        Map<String, Integer> reordered = new LinkedHashMap<>();
        reordered.put("b", 2);
        reordered.put("a", 1);

        IdempotencyResult<JsonNode> initial = execute(key, first);
        IdempotencyResult<JsonNode> replay = execute(key, reordered);
        assertThat(replay.statusCode()).isEqualTo(HttpStatus.CREATED.value());
        assertThat(replay.body()).isEqualTo(initial.body());
        assertThat(balance()).isEqualTo(1010);
        assertCode(() -> execute(key, Map.of("a", 3)), ErrorCode.IDEMPOTENCY_KEY_REUSED);
        assertThat(balance()).isEqualTo(1010);
    }

    @Test
    void failedResponseRollsBackAndSameKeyCanRetry() {
        String key = UUID.randomUUID().toString();
        IdempotencyResult<JsonNode> failed = idempotency.execute(1L, key, true, OPERATION, 11L, Map.of("a", 1),
                () -> access.requireGame(1L, 11L), () -> {
                    addGold();
                    return new IdempotencyResult<>(503, Map.of("error", "AI_SERVICE_UNAVAILABLE"));
                });
        assertThat(failed.statusCode()).isEqualTo(503);
        assertThat(balance()).isEqualTo(1000);
        assertThat(execute(key, Map.of("a", 1)).statusCode()).isEqualTo(HttpStatus.CREATED.value());
        assertThat(balance()).isEqualTo(1010);
    }

    @Test
    void sameKeyInProgressReturnsConflictWithoutRepeatingEffect() throws Exception {
        String key = UUID.randomUUID().toString();
        CountDownLatch processing = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try (var executor = Executors.newSingleThreadExecutor()) {
            var future = executor.submit(() -> idempotency.execute(1L, key, true, OPERATION, 11L, Map.of("a", 1),
                    () -> access.requireGame(1L, 11L), () -> {
                        processing.countDown();
                        try {
                            if (!release.await(10, TimeUnit.SECONDS)) {
                                throw new IllegalStateException("테스트 요청 대기 시간 초과");
                            }
                        } catch (InterruptedException exception) {
                            Thread.currentThread().interrupt();
                            throw new IllegalStateException(exception);
                        }
                        addGold();
                        return new IdempotencyResult<>(HttpStatus.CREATED.value(), Map.of("gold", balance()));
                    }));
            try {
                assertThat(processing.await(10, TimeUnit.SECONDS)).isTrue();
                assertCode(() -> execute(key, Map.of("a", 1)), ErrorCode.IDEMPOTENCY_KEY_REUSED);
            } finally {
                release.countDown();
            }
            assertThat(future.get(10, TimeUnit.SECONDS).statusCode()).isEqualTo(HttpStatus.CREATED.value());
        }
        assertThat(balance()).isEqualTo(1010);
    }

    @Test
    void concurrentHttpRetryGetsConflictWhileFirstRequestHoldsMemberRow() throws Exception {
        String token = sessions.issue(1L);
        String key = UUID.randomUUID().toString();
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> mvc.perform(bearer(post("/v1/games/11/test-action"), token)
                            .header("Idempotency-Key", key))
                    .andReturn());
            try {
                assertThat(probe.processing.await(10, TimeUnit.SECONDS)).isTrue();
                var second = executor.submit(() -> mvc.perform(bearer(post("/v1/games/11/test-action"), token)
                                .header("Idempotency-Key", key))
                        .andReturn());
                MvcResult conflict = second.get(5, TimeUnit.SECONDS);
                assertThat(conflict.getResponse().getStatus()).isEqualTo(409);
                assertThat(conflict.getResponse().getContentAsString()).contains("IDEMPOTENCY_KEY_REUSED");
            } finally {
                probe.release.countDown();
            }
            assertThat(first.get(10, TimeUnit.SECONDS).getResponse().getStatus()).isEqualTo(201);
        }
        assertThat(balance()).isEqualTo(1010);
    }

    @Test
    void allowsConfiguredFrontendCorsPreflight() throws Exception {
        mvc.perform(options("/v1/test/protected")
                        .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Authorization"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:5173"));
    }

    @Test
    void deletedResourceReplayReturnsStoredResultAndNewKeyCannotAccessIt() throws Exception {
        String token = sessions.issue(1L);
        String key = UUID.randomUUID().toString();
        String operation = "POST /v1/games/11/resets";
        idempotency.execute(1L, key, true, operation, 11L, null,
                () -> access.requireGame(1L, 11L), () -> {
                    jdbc.update("DELETE FROM tbl_daughter WHERE daughter_id=11");
                    return new IdempotencyResult<>(HttpStatus.OK.value(), Map.of("reset", true));
                });
        mvc.perform(bearer(post("/v1/games/11/resets"), token).header("Idempotency-Key", key))
                .andExpect(status().isOk()).andExpect(jsonPath("$.reset").value(true));
        mvc.perform(bearer(post("/v1/games/99/resets"), token).header("Idempotency-Key", key))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.businessCode").value("IDEMPOTENCY_KEY_REUSED"));
        mvc.perform(bearer(post("/v1/games/11/resets"), token).header("Idempotency-Key", UUID.randomUUID()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.businessCode").value("GAME_NOT_FOUND"));
    }

    private MockHttpServletRequestBuilder bearer(MockHttpServletRequestBuilder request, String token) {
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    private UUID tokenId(String token) {
        return tokens.parse(token).jti();
    }

    private String reason(String token) {
        return jdbc.queryForObject("SELECT revoked_reason FROM tbl_session WHERE jti = ?",
                String.class, tokenId(token));
    }

    private Instant revokedAt(String token) {
        return jdbc.queryForObject("SELECT revoked_at FROM tbl_session WHERE jti = ?",
                java.time.OffsetDateTime.class, tokenId(token)).toInstant();
    }


    private void assertCode(Runnable action, ErrorCode expected) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(BusinessException.class,
                exception -> assertThat(exception.getErrorCode()).isEqualTo(expected));
    }

    private IdempotencyResult<JsonNode> execute(String key, Object input) {
        return idempotency.execute(1L, key, true, OPERATION, 11L, input,
                () -> access.requireGame(1L, 11L), () -> {
                    addGold();
                    return new IdempotencyResult<>(HttpStatus.CREATED.value(), Map.of("gold", balance()));
                });
    }

    private void addGold() {
        jdbc.update("UPDATE tbl_member SET gold_balance=gold_balance+10 WHERE member_id=1");
    }

    private int balance() {
        return jdbc.queryForObject("SELECT gold_balance FROM tbl_member WHERE member_id=1", Integer.class);
    }

    @RestController
    static class ProbeController {
        private final IdempotencyService idempotency;
        private final ResourceAccessService access;
        private final JdbcTemplate jdbc;
        private CountDownLatch processing;
        private CountDownLatch release;

        ProbeController(IdempotencyService idempotency, ResourceAccessService access, JdbcTemplate jdbc) {
            this.idempotency = idempotency;
            this.access = access;
            this.jdbc = jdbc;
        }

        @GetMapping("/v1/test/protected")
        Map<String, Long> protectedRequest(@AuthenticationPrincipal MemberPrincipal member) {
            return Map.of("memberId", member.memberId());
        }

        @PostMapping("/internal/v1/ai-callbacks/document-processing")
        void service() {
        }

        @GetMapping({"/v1/games/{gameId}", "/v1/documents/{documentId}"})
        void resource() {
        }

        @PutMapping("/v1/debug/games/{gameId}/stats")
        void debug() {
        }

        @PostMapping("/v1/games/{gameId}/test-action")
        ResponseEntity<JsonNode> testAction(@AuthenticationPrincipal MemberPrincipal member,
                                             @PathVariable long gameId,
                                             @RequestHeader("Idempotency-Key") String key) {
            IdempotencyResult<JsonNode> result = idempotency.execute(member.memberId(), key, true, "POST /v1/games/" + gameId + "/test-action",
                    gameId, null, () -> access.requireGame(member.memberId(), gameId), () -> {
                        jdbc.update("UPDATE tbl_member SET gold_balance=gold_balance+10 WHERE member_id=?", member.memberId());
                        processing.countDown();
                        try {
                            if (!release.await(10, TimeUnit.SECONDS)) {
                                throw new IllegalStateException("테스트 요청 대기 시간 초과");
                            }
                        } catch (InterruptedException exception) {
                            Thread.currentThread().interrupt();
                            throw new IllegalStateException(exception);
                        }
                        return new IdempotencyResult<>(HttpStatus.CREATED.value(), Map.of("gold", 1010));
                    });
            return toResponse(result);
        }

        @PostMapping("/v1/games/{gameId}/resets")
        ResponseEntity<JsonNode> replayReset(@AuthenticationPrincipal MemberPrincipal member,
                                             @PathVariable long gameId,
                                             @RequestHeader("Idempotency-Key") String key) {
            IdempotencyResult<JsonNode> result = idempotency.execute(member.memberId(), key, true, "POST /v1/games/" + gameId + "/resets",
                    gameId, null, () -> access.requireGame(member.memberId(), gameId),
                    () -> new IdempotencyResult<>(HttpStatus.OK.value(), Map.of("reset", true)));
            return toResponse(result);
        }

        private ResponseEntity<JsonNode> toResponse(IdempotencyResult<JsonNode> result) {
            HttpHeaders headers = new HttpHeaders();
            result.headers().forEach(headers::put);
            return ResponseEntity.status(result.statusCode()).headers(headers).body(result.body());
        }
    }

    @TestConfiguration
    static class ClockConfiguration {
        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock();
        }
    }

    static class MutableClock extends Clock {
        private Instant instant = START;

        void set(Instant instant) {
            this.instant = instant;
        }

        void advance(Duration duration) {
            instant = instant.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return Clock.fixed(instant, zone);
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
