package com.parentingbystudy.backend.subscription;

import com.parentingbystudy.backend.auth.service.SessionService;
import com.parentingbystudy.backend.global.idempotency.IdempotencyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.endsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 구독 신청 (SUB-API-003)
@SpringBootTest(properties = "app.jwt.secret=sub-api-003-subscription-secret-32bytes")
@AutoConfigureMockMvc
@Sql("/auth007-data.sql")
class SubscriptionIntegrationTest {

    private static final long MEMBER = 1L;
    private static final String MONTHLY = "{\"plan\":\"MONTHLY\"}";

    @Autowired private MockMvc mvc;
    @Autowired private SessionService sessions;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObjectMapper mapper;
    @MockitoSpyBean private IdempotencyRepository idempotencyRepository;

    private String token;

    @TestConfiguration(proxyBeanMethods = false)
    static class DatabaseConfiguration {

        // 테스트용 PostgreSQL (pgvector 확장 포함)
        @Bean
        @ServiceConnection
        PostgreSQLContainer postgresContainer() {
            return new PostgreSQLContainer(DockerImageName.parse("pgvector/pgvector:pg17")
                    .asCompatibleSubstituteFor("postgres"));
        }
    }

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM tbl_subscription_period");
        token = sessions.issue(MEMBER);
    }

    @Test
    @DisplayName("신청 성공 시 30일 구독 등록, 과목 잠금 해제")
    void subscribe() throws Exception {
        jdbc.update("UPDATE tbl_member_material SET quota_locked = TRUE WHERE material_id = 22");

        request(key(), MONTHLY).andExpect(status().isCreated())
                .andExpect(jsonPath("$.subscriptionId").isString())
                .andExpect(jsonPath("$.status").value("SUBSCRIBED"))
                .andExpect(jsonPath("$.startsAt").value(endsWith("+09:00")));

        assertThat(count("SELECT count(*) FROM tbl_subscription_period WHERE member_id = 1 "
                + "AND ends_at - starts_at = INTERVAL '30 days'")).isOne();
        assertThat(count("SELECT count(*) FROM tbl_member_material WHERE member_id = 1 AND quota_locked")).isZero();
        assertThat(count("SELECT count(*) FROM tbl_member_material WHERE member_id = 2 AND quota_locked")).isOne();
        mvc.perform(get("/v1/members/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(jsonPath("$.plan").value("SUBSCRIBED"));
    }

    @Test
    @DisplayName("같은 키 재전송 시 처음 응답 반환")
    void replay() throws Exception {
        String key = key();
        String first = request(key, MONTHLY).andReturn().getResponse().getContentAsString();
        String second = request(key, MONTHLY).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        assertThat(mapper.readTree(second)).isEqualTo(mapper.readTree(first));
        assertThat(count("SELECT count(*) FROM tbl_subscription_period")).isOne();
    }

    @Test
    @DisplayName("구독 중 재신청 시 409, 만료 후에는 신청 가능")
    void alreadyActive() throws Exception {
        request(key(), MONTHLY).andExpect(status().isCreated());
        request(key(), MONTHLY).andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("SUBSCRIPTION_ALREADY_ACTIVE"));

        jdbc.update("UPDATE tbl_subscription_period SET starts_at = now() - INTERVAL '31 days', "
                + "ends_at = now() - INTERVAL '1 day'");
        request(key(), MONTHLY).andExpect(status().isCreated());
        assertThat(count("SELECT count(*) FROM tbl_subscription_period")).isEqualTo(2);
    }

    @Test
    @DisplayName("동시 신청 시 한 건만 등록")
    void concurrent() throws Exception {
        var start = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = executor.submit(() -> {
                start.await();
                return request(key(), MONTHLY).andReturn().getResponse().getStatus();
            });
            var second = executor.submit(() -> {
                start.await();
                return request(key(), MONTHLY).andReturn().getResponse().getStatus();
            });
            start.countDown();
            assertThat(new Integer[]{first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS)})
                    .containsExactlyInAnyOrder(201, 409);
        }
        assertThat(count("SELECT count(*) FROM tbl_subscription_period")).isOne();
    }

    @Test
    @DisplayName("처리 중 오류 시 모두 취소, 같은 키로 재신청 가능")
    void rollback() throws Exception {
        String key = key();
        // 구독 등록과 잠금 해제가 끝난 뒤, 응답 저장에서 첫 요청만 실패
        doThrow(new IllegalStateException("응답 저장 실패")).doCallRealMethod()
                .when(idempotencyRepository).save(anyLong(), any(), any());

        request(key, MONTHLY).andExpect(status().isInternalServerError());
        assertThat(count("SELECT count(*) FROM tbl_subscription_period")).isZero();
        assertThat(count("SELECT count(*) FROM tbl_member_material WHERE material_id = 12 AND quota_locked")).isOne();

        request(key, MONTHLY).andExpect(status().isCreated());
        assertThat(count("SELECT count(*) FROM tbl_subscription_period")).isOne();
        assertThat(count("SELECT count(*) FROM tbl_member_material WHERE material_id = 12 AND quota_locked")).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"plan\":null}", "{\"plan\":\"\"}", "{\"plan\":\"YEARLY\"}"})
    @DisplayName("지원하지 않는 상품은 400")
    void invalidPlan(String body) throws Exception {
        request(key(), body).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("plan"));
    }

    @Test
    @DisplayName("요청 키 누락 시 400, 로그인하지 않으면 401")
    void invalidRequest() throws Exception {
        mvc.perform(post("/v1/subscriptions").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(MONTHLY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("Idempotency-Key"));
        mvc.perform(post("/v1/subscriptions").header("Idempotency-Key", key())
                        .contentType(MediaType.APPLICATION_JSON).content(MONTHLY))
                .andExpect(status().isUnauthorized());
    }

    // 구독 신청 요청
    private ResultActions request(String key, String body) throws Exception {
        return mvc.perform(post("/v1/subscriptions").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    // 저장된 행 수 조회
    private long count(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }

    // 새 요청 키 생성
    private static String key() {
        return UUID.randomUUID().toString();
    }
}