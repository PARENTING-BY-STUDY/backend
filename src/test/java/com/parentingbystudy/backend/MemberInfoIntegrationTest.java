package com.parentingbystudy.backend;

import com.parentingbystudy.backend.auth.service.SessionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt.secret=auth-api-009-member-info-test-secret-32bytes")
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, MemberInfoIntegrationTest.ClockConfiguration.class})
@Sql("/auth007-data.sql")
class MemberInfoIntegrationTest {

    private static final String PATH = "/v1/members/me";
    private static final long MEMBER_ID = 2L;
    private static final Instant NOW = Instant.parse("2026-12-18T00:00:00Z");

    @Autowired private MockMvc mvc;
    @Autowired private SessionService sessions;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void returnsAuthenticatedMembersProfileAndDoesNotUseAnotherMembersSubscription() throws Exception {
        mvc.perform(get(PATH).param("memberId", "1").header(HttpHeaders.AUTHORIZATION, bearer(sessions.issue(MEMBER_ID))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("user@example.com"))
                .andExpect(jsonPath("$.nickname").value("회원"))
                .andExpect(jsonPath("$.plan").value("FREE"))
                .andExpect(jsonPath("$.subscriptionEndsAt").hasJsonPath())
                .andExpect(jsonPath("$.subscriptionEndsAt").value(nullValue()));
    }

    @Test
    void includesNullEmailWhenTheMemberHasNoEmail() throws Exception {
        jdbc.update("UPDATE tbl_member SET email = NULL WHERE member_id = ?", MEMBER_ID);

        memberInfo(sessions.issue(MEMBER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").hasJsonPath())
                .andExpect(jsonPath("$.email").value(nullValue()))
                .andExpect(jsonPath("$.nickname").value("회원"))
                .andExpect(jsonPath("$.plan").value("FREE"));
    }

    @ParameterizedTest
    @CsvSource({
            "2026-12-17T00:00:00Z, 2026-12-31T14:59:59Z",
            "2026-12-18T00:00:00Z, 2026-12-31T14:59:59Z"
    })
    void returnsSubscribedAndKoreanOffsetForAnActivePeriod(String startsAt, String endsAt) throws Exception {
        addSubscription(startsAt, endsAt);
        addSubscription("2027-01-01T00:00:00Z", "2027-01-31T00:00:00Z");

        memberInfo(sessions.issue(MEMBER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plan").value("SUBSCRIBED"))
                .andExpect(jsonPath("$.subscriptionEndsAt").value("2026-12-31T23:59:59+09:00"));
    }

    @ParameterizedTest
    @CsvSource({
            "2026-12-17T00:00:00Z, 2026-12-17T23:59:59Z",
            "2026-12-17T00:00:00Z, 2026-12-18T00:00:00Z",
            "2026-12-18T00:00:01Z, 2026-12-31T00:00:00Z"
    })
    void returnsFreeForAnExpiredOrFuturePeriod(String startsAt, String endsAt) throws Exception {
        addSubscription(startsAt, endsAt);

        memberInfo(sessions.issue(MEMBER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plan").value("FREE"))
                .andExpect(jsonPath("$.subscriptionEndsAt").hasJsonPath())
                .andExpect(jsonPath("$.subscriptionEndsAt").value(nullValue()));
    }

    @Test
    void usesCommonErrorsForMissingAndInvalidAuthentication() throws Exception {
        mvc.perform(get(PATH))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("AUTHENTICATION_REQUIRED"));
        memberInfo("invalid-token")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("AUTH_TOKEN_INVALID"));
    }

    @Test
    void usesCommonErrorsForAnExpiredOrReplacedSession() throws Exception {
        String oldToken = sessions.issue(MEMBER_ID);
        String currentToken = sessions.issue(MEMBER_ID);
        memberInfo(oldToken)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("SESSION_REPLACED"));

        OffsetDateTime expiredAt = NOW.minus(Duration.ofHours(24)).atOffset(ZoneOffset.UTC);
        jdbc.update("""
                UPDATE tbl_session SET issued_at = ?, last_activity_at = ?
                WHERE member_id = ? AND revoked_at IS NULL
                """, expiredAt, expiredAt, MEMBER_ID);

        memberInfo(currentToken)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("AUTH_TOKEN_EXPIRED"));
    }

    private void addSubscription(String startsAt, String endsAt) {
        jdbc.update("""
                INSERT INTO tbl_subscription_period(member_id, starts_at, ends_at) VALUES (?, ?, ?)
                """, MEMBER_ID, OffsetDateTime.parse(startsAt), OffsetDateTime.parse(endsAt));
    }

    private ResultActions memberInfo(String token) throws Exception {
        return mvc.perform(get(PATH).header(HttpHeaders.AUTHORIZATION, bearer(token)));
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ClockConfiguration {

        @Bean
        @Primary
        Clock memberInfoClock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }
    }
}
