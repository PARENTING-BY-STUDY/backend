package com.parentingbystudy.backend;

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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.stream.Stream;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt.secret=auth-api-006-integration-test-secret-32bytes")
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, MemberEntryIntegrationTest.ClockConfiguration.class})
@Sql("/auth006-data.sql")
class MemberEntryIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-18T00:00:00Z");
    private static final String ENTRY_PATH = "/v1/members/me/entry";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private SessionService sessions;

    @Autowired
    private JdbcTemplate jdbc;

    @ParameterizedTest
    @MethodSource("entryCases")
    void returnsEntryState(long memberId, String gameId, boolean endingSeen,
                           boolean subscribed, String nextScreen) throws Exception {
        ResultActions response = entry(sessions.issue(memberId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gameId").hasJsonPath())
                .andExpect(jsonPath("$.endingSeen").value(endingSeen))
                .andExpect(jsonPath("$.subscribed").value(subscribed))
                .andExpect(jsonPath("$.nextScreen").value(nextScreen))
                .andExpect(jsonPath("$.deleteScheduledAt").doesNotHaveJsonPath());

        if (gameId == null) {
            response.andExpect(jsonPath("$.gameId").value(nullValue()));
        } else {
            response.andExpect(jsonPath("$.gameId").value(gameId));
        }
    }

    static Stream<Arguments> entryCases() {
        return Stream.of(
                Arguments.of(101L, null, false, false, "CREATE_DAUGHTER"),
                Arguments.of(102L, "202", false, false, "MAIN"),
                Arguments.of(103L, "203", false, false, "MAIN"),
                Arguments.of(104L, null, true, false, "SUBSCRIPTION"),
                Arguments.of(105L, null, true, true, "CREATE_DAUGHTER"),
                Arguments.of(106L, null, true, false, "SUBSCRIPTION"),
                Arguments.of(107L, null, true, false, "SUBSCRIPTION"),
                Arguments.of(108L, "208", true, false, "MAIN"),
                Arguments.of(110L, null, false, false, "CREATE_DAUGHTER"),
                // 엔딩 상세를 삭제해도 첫 엔딩 시각이 남으면 구독 화면으로 진입한다.
                Arguments.of(111L, null, false, false, "SUBSCRIPTION"),
                Arguments.of(112L, null, true, true, "CREATE_DAUGHTER"),
                // 엔딩 상세는 endingSeen에 반영하지만 구독 화면 분기는 최초 엔딩 시각을 확인한다.
                Arguments.of(113L, null, true, false, "CREATE_DAUGHTER"),
                Arguments.of(114L, null, false, false, "CREATE_DAUGHTER")
        );
    }

    @Test
    void withdrawalPendingTakesPriorityOverActiveDaughterAndSubscription() throws Exception {
        String token = sessions.issue(109L);
        entry(token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gameId").hasJsonPath())
                .andExpect(jsonPath("$.gameId").value(nullValue()))
                .andExpect(jsonPath("$.endingSeen").value(true))
                .andExpect(jsonPath("$.subscribed").value(true))
                .andExpect(jsonPath("$.nextScreen").value("WITHDRAWAL_PENDING"))
                .andExpect(jsonPath("$.deleteScheduledAt").value("2026-12-25T00:00:00Z"));
    }

    @Test
    void rejectsMissingAndInvalidAuthentication() throws Exception {
        mvc.perform(get(ENTRY_PATH))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("AUTHENTICATION_REQUIRED"));

        entry("invalid-token")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("AUTH_TOKEN_INVALID"));
    }

    @Test
    void rejectsIdleExpiredSession() throws Exception {
        String token = sessions.issue(101L);
        OffsetDateTime expiredActivityAt = NOW.minus(Duration.ofHours(24)).atOffset(ZoneOffset.UTC);
        jdbc.update("""
                UPDATE tbl_session
                SET issued_at = ?, last_activity_at = ?
                WHERE member_id = ?
                """, expiredActivityAt, expiredActivityAt, 101L);

        entry(token)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("AUTH_TOKEN_EXPIRED"));
    }

    @Test
    void rejectsSessionReplacedByAnotherLogin() throws Exception {
        String oldToken = sessions.issue(101L);
        String currentToken = sessions.issue(101L);

        entry(oldToken)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("SESSION_REPLACED"));

        entry(currentToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextScreen").value("CREATE_DAUGHTER"));
    }

    private ResultActions entry(String token) throws Exception {
        return mvc.perform(get(ENTRY_PATH).header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ClockConfiguration {

        @Bean
        @Primary
        Clock memberEntryClock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }
    }
}
