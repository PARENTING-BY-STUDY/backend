package com.parentingbystudy.backend.festival.content.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.parentingbystudy.backend.festival.content.dto.response.FestivalContentRetryResponse;
import com.parentingbystudy.backend.festival.core.dto.response.FestivalEventsResponse;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.entity.FestivalFailureStep;
import com.parentingbystudy.backend.festival.core.entity.FestivalState;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.festival.core.service.FestivalEventQueryService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import jakarta.persistence.EntityManager;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;

@Import(FestivalContentRetryIntegrationTest.PostgresTestConfig.class)
@SpringBootTest
@Transactional
class FestivalContentRetryIntegrationTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class PostgresTestConfig {

        @Bean
        @ServiceConnection
        PostgreSQLContainer postgresContainer() {
            return new PostgreSQLContainer(
                    DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres")
            );
        }
    }

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private FestivalRepository festivalRepository;

    @Autowired
    private FestivalContentRetryService festivalContentRetryService;

    @Autowired
    private FestivalEventQueryService festivalEventQueryService;

    @Autowired
    private IdempotencyService idempotencyService;

    @Test
    @DisplayName("실제 DB에서 FAILED 상태 수확제를 재시도하면 PROCESSING으로 전환되고 FES-API-012 조회에서도 실패 사유가 사라진다")
    void retriesFailedFestivalAndReflectsInEventQuery() {
        Long memberId = insertMember("fes-retry-1@example.test", "재시도테스터1");
        Long daughterId = insertDaughter(memberId, "다온", 2, 10);
        Festival failed = festivalRepository.save(Festival.builder()
                .daughterId(daughterId)
                .gameYear(2)
                .eventKind(FestivalEventKind.PINPOINT)
                .festivalState(FestivalState.IN_PROGRESS)
                .contentState(FestivalContentState.FAILED)
                .contentRetryCount(3)
                .contentFailureReason("AI 서버 응답 시간 초과")
                .contentFailureStep(FestivalFailureStep.GENERATION)
                .build());

        FestivalContentRetryResponse response = festivalContentRetryService.retryContent(memberId, daughterId, 2);

        assertThat(response).isEqualTo(new FestivalContentRetryResponse(2, "PROCESSING"));

        entityManager.flush();
        entityManager.clear();

        Festival updated = festivalRepository.findById(failed.getFestivalId()).orElseThrow();
        assertThat(updated.getEventKind()).isEqualTo(FestivalEventKind.PINPOINT);
        assertThat(updated.getFestivalState()).isEqualTo(FestivalState.IN_PROGRESS);
        assertThat(updated.getContentState()).isEqualTo(FestivalContentState.PROCESSING);
        assertThat(updated.getContentRetryCount()).isZero();
        assertThat(updated.getContentFailureReason()).isNull();
        assertThat(updated.getContentFailureStep()).isNull();

        FestivalEventsResponse events = festivalEventQueryService.getFestivalEvents(memberId, daughterId, 2);
        assertThat(events.selectedEvent()).isEqualTo("PINPOINT");
        assertThat(events.contentState()).isEqualTo("PROCESSING");
        assertThat(events.failureReason()).isNull();
    }

    @Test
    @DisplayName("같은 멱등성 키 재요청은 저장된 200 응답을 돌려주고 다른 연차에 재사용하면 409, 새 키 재시도는 409를 반환한다")
    void enforcesIdempotencyAndBlocksDuplicateRetry() {
        Long memberId = insertMember("fes-retry-2@example.test", "재시도테스터2");
        Long daughterId = insertDaughter(memberId, "하율", 2, 10);
        festivalRepository.save(Festival.builder()
                .daughterId(daughterId)
                .gameYear(2)
                .eventKind(FestivalEventKind.SPEED_BELL)
                .festivalState(FestivalState.IN_PROGRESS)
                .contentState(FestivalContentState.FAILED)
                .contentRetryCount(3)
                .contentFailureReason("LLM 일시 장애")
                .contentFailureStep(FestivalFailureStep.GENERATION)
                .build());

        String key = "44444444-4444-4444-8444-444444444444";
        String operation = "POST /v1/games/" + daughterId + "/years/2/festival/content-retries";

        IdempotencyResult<JsonNode> first = idempotencyService.execute(
                memberId,
                key,
                true,
                operation,
                Map.of("gameId", daughterId, "year", 2),
                Map.of(),
                () -> {
                },
                () -> new IdempotencyResult<>(
                        HttpStatus.OK.value(),
                        festivalContentRetryService.retryContent(memberId, daughterId, 2)
                )
        );

        assertThat(first.statusCode()).isEqualTo(200);
        assertThat(first.body().get("year").asInt()).isEqualTo(2);
        assertThat(first.body().get("contentState").asText()).isEqualTo("PROCESSING");

        // 같은 키·같은 요청 재전송은 이미 PROCESSING이어도 최초 200 응답을 그대로 반환
        IdempotencyResult<JsonNode> replayed = idempotencyService.execute(
                memberId,
                key,
                true,
                operation,
                Map.of("gameId", daughterId, "year", 2),
                Map.of(),
                () -> {
                },
                () -> new IdempotencyResult<>(
                        HttpStatus.OK.value(),
                        festivalContentRetryService.retryContent(memberId, daughterId, 2)
                )
        );
        assertThat(replayed.statusCode()).isEqualTo(200);
        assertThat(replayed.body().get("contentState").asText()).isEqualTo("PROCESSING");

        // 같은 키로 다른 대상(year=3)을 요청하면 409 IDEMPOTENCY_KEY_REUSED
        assertThatThrownBy(() -> idempotencyService.execute(
                memberId,
                key,
                true,
                "POST /v1/games/" + daughterId + "/years/3/festival/content-retries",
                Map.of("gameId", daughterId, "year", 3),
                Map.of(),
                () -> {
                },
                () -> new IdempotencyResult<>(
                        HttpStatus.OK.value(),
                        festivalContentRetryService.retryContent(memberId, daughterId, 3)
                )
        ))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.IDEMPOTENCY_KEY_REUSED);

        // 새로운 키로 이미 PROCESSING 상태인 연차를 재시도하면 409 FESTIVAL_CONTENT_NOT_FAILED
        assertThatThrownBy(() -> festivalContentRetryService.retryContent(memberId, daughterId, 2))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.FESTIVAL_CONTENT_NOT_FAILED);
    }

    private Long insertMember(String email, String nickname) {
        return jdbcClient.sql("""
                        INSERT INTO tbl_member (
                            email, nickname, gold_balance,
                            terms_agreed_at, privacy_agreed_at, free_hint_next_reset_at
                        )
                        VALUES (
                            :email, :nickname, 1000,
                            CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + INTERVAL '24 hours'
                        )
                        RETURNING member_id
                        """)
                .param("email", email)
                .param("nickname", nickname)
                .query(Long.class)
                .single();
    }

    private Long insertDaughter(Long memberId, String name, int year, int month) {
        return jdbcClient.sql("""
                        INSERT INTO tbl_daughter (
                            member_id, daughter_name, birth_month, birth_day,
                            lifecycle_state, current_game_year, current_game_month,
                            knowledge, logic, agility, sensitivity
                        )
                        VALUES (
                            :memberId, :name, 3, 15,
                            'RAISING', :year, :month,
                            10, 10, 10, 10
                        )
                        RETURNING daughter_id
                        """)
                .param("memberId", memberId)
                .param("name", name)
                .param("year", year)
                .param("month", month)
                .query(Long.class)
                .single();
    }
}
