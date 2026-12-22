package com.parentingbystudy.backend;

import com.parentingbystudy.backend.auth.entity.MemberAuth;
import com.parentingbystudy.backend.auth.repository.MemberAuthRepository;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt.secret=auth-api-001-integration-test-secret-32bytes")
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, AuthSignupIntegrationTest.FixedClockConfiguration.class})
class AuthSignupIntegrationTest {

    private static final Instant JOINED_AT = Instant.parse("2026-12-18T00:00:00Z");
    private static final String PASSWORD = "Abcd1234!";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoSpyBean
    private MemberAuthRepository memberAuthRepository;

    @Test
    void createsFreeMemberAndEmailAuthWithoutLogin() throws Exception {
        Map<String, Object> request = validRequest();
        request.put("nickname", " \t아빠! " + request.get("nickname").toString().substring(2) + " \n");
        String email = (String) request.get("email");
        String nickname = request.get("nickname").toString().strip();

        var response = submit(request)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.memberId").isString())
                .andExpect(jsonPath("$.nickname").value(nickname))
                .andExpect(jsonPath("$.plan").value("FREE"))
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andExpect(jsonPath("$.password").doesNotExist())
                .andReturn();

        long memberId = Long.parseLong(mapper.readTree(response.getResponse().getContentAsString())
                .get("memberId").stringValue());
        Map<String, Object> member = jdbc.queryForMap("SELECT * FROM tbl_member WHERE member_id = ?", memberId);
        assertThat(member).containsEntry("email", email)
                .containsEntry("nickname", nickname)
                .containsEntry("gold_balance", 1000)
                .containsEntry("shield_auto_enabled", false)
                .containsEntry("subtopic_auto_enabled", false)
                .containsEntry("last_login_at", null)
                .containsEntry("first_ending_at", null);
        assertThat(((Number) member.get("free_hints_used_in_cycle")).intValue()).isZero();
        for (String field : new String[]{"joined_at", "terms_agreed_at", "privacy_agreed_at"}) {
            assertThat(jdbc.queryForObject("SELECT " + field + " FROM tbl_member WHERE member_id = ?",
                    OffsetDateTime.class, memberId).toInstant()).isEqualTo(JOINED_AT);
        }
        assertThat(jdbc.queryForObject("SELECT free_hint_next_reset_at FROM tbl_member WHERE member_id = ?",
                OffsetDateTime.class, memberId).toInstant()).isEqualTo(JOINED_AT.plus(Duration.ofHours(24)));

        Map<String, Object> auth = jdbc.queryForMap("SELECT * FROM tbl_member_auth WHERE member_id = ?", memberId);
        assertThat(auth).containsEntry("login_provider", "EMAIL")
                .containsEntry("provider_subject", null)
                .containsEntry("failure_count", 0)
                .containsEntry("locked_until", null);
        String hash = (String) auth.get("password_hash");
        assertThat(hash).isNotEqualTo(PASSWORD);
        assertThat(new BCryptPasswordEncoder().matches(PASSWORD, hash)).isTrue();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM tbl_session WHERE member_id = ?",
                Integer.class, memberId)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM tbl_subscription_period WHERE member_id = ?",
                Integer.class, memberId)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM tbl_daughter WHERE member_id = ?",
                Integer.class, memberId)).isZero();
    }

    @ParameterizedTest
    @MethodSource("invalidFields")
    void rejectsInvalidInputWithFieldErrors(String field, Object value) throws Exception {
        Map<String, Object> request = validRequest();
        long count = memberCount();
        if (value == null) {
            request.remove(field);
        } else {
            request.put(field, value);
        }

        submit(request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("SIGNUP_INPUT_INVALID"))
                .andExpect(jsonPath("$.fieldErrors[*].field", hasItem(field)));
        assertThat(memberCount()).isEqualTo(count);
    }

    static Stream<Arguments> invalidFields() {
        return Stream.of(
                Arguments.of("email", null),
                Arguments.of("email", "invalid-email"),
                Arguments.of("email", 123),
                Arguments.of("password", null),
                Arguments.of("password", "Abc12!"),
                Arguments.of("password", "Abcdefghijklmnop1234!!"),
                Arguments.of("password", "abcd1234!"),
                Arguments.of("password", "ABCD1234!"),
                Arguments.of("password", "Abcdefgh!"),
                Arguments.of("password", "Abcd12345"),
                Arguments.of("nickname", null),
                Arguments.of("nickname", " \t \n "),
                Arguments.of("nickname", "   가 "),
                Arguments.of("nickname", "가나다라마바사아자차카타파하가나 A"),
                Arguments.of("nickname", 1234),
                Arguments.of("termsAgreed", null),
                Arguments.of("termsAgreed", false),
                Arguments.of("termsAgreed", "true"),
                Arguments.of("privacyAgreed", null),
                Arguments.of("privacyAgreed", false),
                Arguments.of("privacyAgreed", 1)
        );
    }

    @Test
    void rejectsMalformedBody() throws Exception {
        mvc.perform(post("/v1/auth/signup").contentType("application/json").content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("SIGNUP_INPUT_INVALID"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("body"));
    }

    @Test
    void rejectsDuplicateEmailAndNormalizedNickname() throws Exception {
        Map<String, Object> first = validRequest();
        submit(first).andExpect(status().isCreated());
        long count = memberCount();

        Map<String, Object> duplicateEmail = validRequest();
        duplicateEmail.put("email", first.get("email"));
        submit(duplicateEmail)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("EMAIL_ALREADY_EXISTS"))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());

        Map<String, Object> duplicateNickname = validRequest();
        duplicateNickname.put("nickname", " " + first.get("nickname") + "\t");
        submit(duplicateNickname)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("NICKNAME_ALREADY_EXISTS"));
        assertThat(memberCount()).isEqualTo(count);
    }

    @Test
    void storesLowercaseEmailAndRejectsCaseOnlyDuplicate() throws Exception {
        Map<String, Object> first = validRequest();
        String email = first.get("email").toString();
        first.put("email", email.toUpperCase(java.util.Locale.ROOT));

        submit(first).andExpect(status().isCreated());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM tbl_member WHERE email = ?",
                Integer.class, email)).isEqualTo(1);

        Map<String, Object> duplicate = validRequest();
        duplicate.put("email", email);
        submit(duplicate).andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("EMAIL_ALREADY_EXISTS"));
    }

    @Test
    void rejectsDuplicateOfPreviouslyStoredMixedCaseEmail() throws Exception {
        Map<String, Object> existing = validRequest();
        String email = existing.get("email").toString();
        submit(existing).andExpect(status().isCreated());
        jdbc.update("UPDATE tbl_member SET email = ? WHERE email = ?",
                email.toUpperCase(java.util.Locale.ROOT), email);

        Map<String, Object> duplicate = validRequest();
        duplicate.put("email", email);
        submit(duplicate).andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("EMAIL_ALREADY_EXISTS"));
    }

    @Test
    void concurrentSignupsWithDifferentEmailCaseCreateOnlyOneMember() throws Exception {
        Map<String, Object> first = validRequest();
        Map<String, Object> second = validRequest();
        String email = first.get("email").toString();
        second.put("email", email.toUpperCase(java.util.Locale.ROOT));
        CountDownLatch start = new CountDownLatch(1);

        try (var executor = Executors.newFixedThreadPool(2)) {
            var firstResponse = executor.submit(() -> {
                start.await();
                return submit(first).andReturn().getResponse();
            });
            var secondResponse = executor.submit(() -> {
                start.await();
                return submit(second).andReturn().getResponse();
            });
            start.countDown();

            var a = firstResponse.get(30, TimeUnit.SECONDS);
            var b = secondResponse.get(30, TimeUnit.SECONDS);
            assertThat(new int[]{a.getStatus(), b.getStatus()}).containsExactlyInAnyOrder(201, 409);
            var conflict = a.getStatus() == 409 ? a : b;
            assertThat(mapper.readTree(conflict.getContentAsString()).get("businessCode").stringValue())
                    .isEqualTo("EMAIL_ALREADY_EXISTS");
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM tbl_member WHERE lower(email) = ?",
                Integer.class, email)).isEqualTo(1);
    }

    @ParameterizedTest
    @MethodSource("duplicateFields")
    void concurrentSignupsCreateOnlyOneMember(String field, String errorCode) throws Exception {
        Map<String, Object> first = validRequest();
        Map<String, Object> second = validRequest();
        second.put(field, first.get(field));
        long count = memberCount();
        CountDownLatch start = new CountDownLatch(1);

        try (var executor = Executors.newFixedThreadPool(2)) {
            var firstResponse = executor.submit(() -> {
                start.await();
                return submit(first).andReturn().getResponse();
            });
            var secondResponse = executor.submit(() -> {
                start.await();
                return submit(second).andReturn().getResponse();
            });
            start.countDown();

            var a = firstResponse.get(30, TimeUnit.SECONDS);
            var b = secondResponse.get(30, TimeUnit.SECONDS);
            assertThat(new int[]{a.getStatus(), b.getStatus()}).containsExactlyInAnyOrder(201, 409);
            var conflict = a.getStatus() == 409 ? a : b;
            assertThat(mapper.readTree(conflict.getContentAsString()).get("businessCode").stringValue())
                    .isEqualTo(errorCode);
        }
        assertThat(memberCount()).isEqualTo(count + 1);
    }

    static Stream<Arguments> duplicateFields() {
        return Stream.of(
                Arguments.of("email", "EMAIL_ALREADY_EXISTS"),
                Arguments.of("nickname", "NICKNAME_ALREADY_EXISTS")
        );
    }

    @Test
    void rollsBackMemberWhenAuthSaveFails() throws Exception {
        Map<String, Object> request = validRequest();
        long count = memberCount();
        doThrow(new IllegalStateException("인증 정보 저장 실패 테스트"))
                .when(memberAuthRepository).save(any(MemberAuth.class));

        submit(request)
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.businessCode").value("INTERNAL_SERVER_ERROR"));
        assertThat(memberCount()).isEqualTo(count);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM tbl_member WHERE email = ?",
                Integer.class, request.get("email"))).isZero();
    }

    private ResultActions submit(Map<String, Object> request) throws Exception {
        return mvc.perform(post("/v1/auth/signup").contentType("application/json")
                .content(mapper.writeValueAsString(request)));
    }

    private Map<String, Object> validRequest() {
        String unique = UUID.randomUUID().toString().substring(0, 8);
        return new HashMap<>(Map.of(
                "email", unique + "@example.test",
                "password", PASSWORD,
                "nickname", "아빠" + unique,
                "termsAgreed", true,
                "privacyAgreed", true
        ));
    }

    private long memberCount() {
        return jdbc.queryForObject("SELECT count(*) FROM tbl_member", Long.class);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedClockConfiguration {

        @Bean
        @Primary
        Clock signupClock() {
            return Clock.fixed(JOINED_AT, ZoneOffset.UTC);
        }
    }
}
