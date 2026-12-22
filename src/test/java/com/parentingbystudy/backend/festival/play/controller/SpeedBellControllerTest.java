package com.parentingbystudy.backend.festival.play.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.parentingbystudy.backend.auth.service.SessionService;
import com.parentingbystudy.backend.festival.core.dto.response.FestivalResultResponse;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBellCardResponse;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBellContentResponse;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBellMatchSummaryResponse;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBellNextRoundResponse;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBellScoreResponse;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBellStrikeResponse;
import com.parentingbystudy.backend.festival.play.service.SpeedBellQueryService;
import com.parentingbystudy.backend.festival.play.service.SpeedBellSubmissionService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.ErrorResponse;
import com.parentingbystudy.backend.global.error.GlobalExceptionHandler;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import com.parentingbystudy.backend.global.security.SecurityConfig;
import com.parentingbystudy.backend.global.security.SecurityErrorWriter;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@WebMvcTest(controllers = SpeedBellController.class)
@Import({SecurityConfig.class, SecurityErrorWriter.class, GlobalExceptionHandler.class})
class SpeedBellControllerTest {

    private static final String TEST_AUTHORIZATION = "Bearer speed-bell-token";
    private static final String TEST_IDEMPOTENCY_KEY = "22222222-2222-2222-2222-222222222222";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private SpeedBellQueryService speedBellQueryService;

    @MockitoBean
    private SpeedBellSubmissionService speedBellSubmissionService;

    @MockitoBean
    private SessionService sessionService;

    @MockitoBean
    private ResourceAccessService resourceAccessService;

    @MockitoBean
    private IdempotencyService idempotencyService;

    @BeforeEach
    void authenticateMember() {
        given(sessionService.authenticate("speed-bell-token"))
                .willReturn(new SessionService.AuthenticatedSession(new MemberPrincipal(10L, null), false));
    }

    @Test
    @DisplayName("인증된 사용자가 스피드벨 카드를 조회하면 200과 명세 형식의 JSON을 반환한다")
    void returns200WithSpeedBellCards() throws Exception {
        given(speedBellQueryService.getSpeedBellContent(10L, 1L, 1, 200L))
                .willReturn(new SpeedBellContentResponse(
                        "501",
                        1,
                        10,
                        List.of(
                                new SpeedBellCardResponse("1001", "QUESTION", "어떤 조건에서 적용되는가?"),
                                new SpeedBellCardResponse("1002", "ANSWER", "트랜잭션의 원자성")
                        ),
                        -1,
                        2
                ));

        mockMvc.perform(get("/v1/games/1/years/1/festival/matches/200/speed-bell")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roundId").value("501"))
                .andExpect(jsonPath("$.roundNo").value(1))
                .andExpect(jsonPath("$.totalRounds").value(10))
                .andExpect(jsonPath("$.visibleCards.length()").value(2))
                .andExpect(jsonPath("$.visibleCards[0].cardId").value("1001"))
                .andExpect(jsonPath("$.visibleCards[0].type").value("QUESTION"))
                .andExpect(jsonPath("$.visibleCards[0].text").value("어떤 조건에서 적용되는가?"))
                .andExpect(jsonPath("$.visibleCards[1].cardId").value("1002"))
                .andExpect(jsonPath("$.visibleCards[1].type").value("ANSWER"))
                .andExpect(jsonPath("$.visibleCards[1].text").value("트랜잭션의 원자성"))
                .andExpect(jsonPath("$.myScore").value(-1))
                .andExpect(jsonPath("$.opponentScore").value(2))
                .andExpect(jsonPath("$.matched").doesNotExist());
    }

    @Test
    @DisplayName("미인증 요청은 401 AUTHENTICATION_REQUIRED, 만료 토큰은 401 AUTH_TOKEN_EXPIRED를 반환한다")
    void returns401ForAuthErrors() throws Exception {
        mockMvc.perform(get("/v1/games/1/years/1/festival/matches/200/speed-bell"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.statusCode").value(401))
                .andExpect(jsonPath("$.businessCode").value("AUTHENTICATION_REQUIRED"))
                .andExpect(jsonPath("$.message").value("로그인이 필요합니다."));

        given(sessionService.authenticate("expired-token"))
                .willThrow(new BusinessException(ErrorCode.AUTH_TOKEN_EXPIRED));

        mockMvc.perform(get("/v1/games/1/years/1/festival/matches/200/speed-bell")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer expired-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.statusCode").value(401))
                .andExpect(jsonPath("$.businessCode").value("AUTH_TOKEN_EXPIRED"))
                .andExpect(jsonPath("$.message").value("로그인 정보가 만료되었습니다."));
    }

    @Test
    @DisplayName("권한·리소스 부재 오류는 각각 403·404로 반환한다")
    void returns403And404Errors() throws Exception {
        given(speedBellQueryService.getSpeedBellContent(10L, 2L, 1, 200L))
                .willThrow(new BusinessException(ErrorCode.GAME_ACCESS_DENIED));
        mockMvc.perform(get("/v1/games/2/years/1/festival/matches/200/speed-bell")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode").value("GAME_ACCESS_DENIED"));

        given(speedBellQueryService.getSpeedBellContent(10L, 999L, 1, 200L))
                .willThrow(new BusinessException(ErrorCode.GAME_NOT_FOUND));
        mockMvc.perform(get("/v1/games/999/years/1/festival/matches/200/speed-bell")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode").value("GAME_NOT_FOUND"));

        given(speedBellQueryService.getSpeedBellContent(10L, 1L, 1, 999L))
                .willThrow(new BusinessException(ErrorCode.MATCH_NOT_FOUND));
        mockMvc.perform(get("/v1/games/1/years/1/festival/matches/999/speed-bell")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode").value("MATCH_NOT_FOUND"));
    }

    @Test
    @DisplayName("종목 미선택·준비 중·진행 불가·종료 경기는 409, 생성 실패는 503으로 반환한다")
    void returns409And503Errors() throws Exception {
        given(speedBellQueryService.getSpeedBellContent(10L, 1L, 1, 200L))
                .willThrow(new BusinessException(ErrorCode.FESTIVAL_EVENT_NOT_SELECTED));
        mockMvc.perform(get("/v1/games/1/years/1/festival/matches/200/speed-bell")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("FESTIVAL_EVENT_NOT_SELECTED"));

        given(speedBellQueryService.getSpeedBellContent(10L, 1L, 1, 201L))
                .willThrow(new BusinessException(ErrorCode.FESTIVAL_CONTENT_NOT_READY));
        mockMvc.perform(get("/v1/games/1/years/1/festival/matches/201/speed-bell")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("FESTIVAL_CONTENT_NOT_READY"));

        given(speedBellQueryService.getSpeedBellContent(10L, 1L, 1, 202L))
                .willThrow(new BusinessException(ErrorCode.MATCH_NOT_PLAYABLE));
        mockMvc.perform(get("/v1/games/1/years/1/festival/matches/202/speed-bell")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("MATCH_NOT_PLAYABLE"));

        given(speedBellQueryService.getSpeedBellContent(10L, 1L, 1, 203L))
                .willThrow(new BusinessException(ErrorCode.MATCH_ALREADY_FINISHED));
        mockMvc.perform(get("/v1/games/1/years/1/festival/matches/203/speed-bell")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("MATCH_ALREADY_FINISHED"));

        given(speedBellQueryService.getSpeedBellContent(10L, 1L, 1, 204L))
                .willThrow(new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE));
        mockMvc.perform(get("/v1/games/1/years/1/festival/matches/204/speed-bell")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.businessCode").value("AI_SERVICE_UNAVAILABLE"));
    }

    @Test
    @DisplayName("잘못된 경로 변수는 400 INVALID_INPUT, 예상치 못한 오류는 500 INTERNAL_SERVER_ERROR를 반환한다")
    void returns400And500Errors() throws Exception {
        given(speedBellQueryService.getSpeedBellContent(10L, 1L, 1, 0L))
                .willThrow(new BusinessException(
                        ErrorCode.INVALID_INPUT,
                        List.of(new ErrorResponse.FieldError("matchId", "1 이상의 정수여야 합니다."))
                ));
        mockMvc.perform(get("/v1/games/1/years/1/festival/matches/0/speed-bell")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("matchId"));

        mockMvc.perform(get("/v1/games/1/years/1/festival/matches/abc/speed-bell")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("matchId"));

        given(speedBellQueryService.getSpeedBellContent(10L, 1L, 1, 200L))
                .willThrow(new RuntimeException("sensitive internal detail"));
        mockMvc.perform(get("/v1/games/1/years/1/festival/matches/200/speed-bell")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.businessCode").value("INTERNAL_SERVER_ERROR"))
                .andExpect(jsonPath("$.message").value("서버 내부 오류가 발생했습니다."));
    }

    @Test
    @DisplayName("스피드벨 타격을 정상 제출하면 200과 명세 형식의 JSON을 반환한다")
    void submitsStrikeAndReturns200() throws Exception {
        stubIdempotencyPassThrough();
        given(speedBellSubmissionService.submitStrike(anyLong(), anyLong(), anyInt(), anyLong(), any()))
                .willReturn(new SpeedBellStrikeResponse(
                        true,
                        true,
                        1,
                        0,
                        new SpeedBellNextRoundResponse("502"),
                        new SpeedBellMatchSummaryResponse(
                                "200",
                                "QUARTER_FINAL",
                                null,
                                new SpeedBellScoreResponse(1, 0)
                        ),
                        null,
                        null
                ));

        mockMvc.perform(post("/v1/games/1/years/1/festival/matches/200/speed-bell/strikes")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION)
                        .header(IdempotencyKey.HEADER, TEST_IDEMPOTENCY_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "roundId": "501",
                                  "cardId": "1002",
                                  "action": "STRIKE",
                                  "elapsedMs": 430
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accepted").value(true))
                .andExpect(jsonPath("$.matched").value(true))
                .andExpect(jsonPath("$.myScore").value(1))
                .andExpect(jsonPath("$.opponentScore").value(0))
                .andExpect(jsonPath("$.nextRound.roundId").value("502"))
                .andExpect(jsonPath("$.match.matchId").value("200"))
                .andExpect(jsonPath("$.match.round").value("QUARTER_FINAL"))
                .andExpect(jsonPath("$.match.winner").isEmpty())
                .andExpect(jsonPath("$.match.score.myScore").value(1))
                .andExpect(jsonPath("$.match.score.opponentScore").value(0))
                .andExpect(jsonPath("$.nextMatch").isEmpty())
                .andExpect(jsonPath("$.result").isEmpty());
    }

    @Test
    @DisplayName("토너먼트 종료 시 result를 포함한 200 JSON을 반환한다")
    void submitsFinalStrikeAndReturnsResult() throws Exception {
        stubIdempotencyPassThrough();
        given(speedBellSubmissionService.submitStrike(anyLong(), anyLong(), anyInt(), anyLong(), any()))
                .willReturn(new SpeedBellStrikeResponse(
                        true,
                        true,
                        3,
                        4,
                        null,
                        new SpeedBellMatchSummaryResponse(
                                "205",
                                "SEMI_FINAL",
                                "OPPONENT",
                                new SpeedBellScoreResponse(3, 4)
                        ),
                        null,
                        new FestivalResultResponse("SEMI_FINAL_OUT", "B", "AGILITY", 1, 300, 11)
                ));

        mockMvc.perform(post("/v1/games/1/years/1/festival/matches/205/speed-bell/strikes")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION)
                        .header(IdempotencyKey.HEADER, TEST_IDEMPOTENCY_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "roundId": "510",
                                  "cardId": "1020",
                                  "action": "PASS",
                                  "elapsedMs": 1200
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.match.winner").value("OPPONENT"))
                .andExpect(jsonPath("$.nextMatch").isEmpty())
                .andExpect(jsonPath("$.result.place").value("SEMI_FINAL_OUT"))
                .andExpect(jsonPath("$.result.grade").value("B"))
                .andExpect(jsonPath("$.result.stat").value("AGILITY"))
                .andExpect(jsonPath("$.result.statBonus").value(1))
                .andExpect(jsonPath("$.result.gold").value(300))
                .andExpect(jsonPath("$.result.nextMonth").value(11));
    }

    @Test
    @DisplayName("타격 제출 시 필수 입력 누락·음수 elapsedMs는 400 INVALID_INPUT, 멱등키 충돌은 409 IDEMPOTENCY_KEY_REUSED를 반환한다")
    void returns400And409OnStrikeValidationAndIdempotencyConflict() throws Exception {
        mockMvc.perform(post("/v1/games/1/years/1/festival/matches/200/speed-bell/strikes")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION)
                        .header(IdempotencyKey.HEADER, TEST_IDEMPOTENCY_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "roundId": "",
                                  "cardId": "1002",
                                  "action": "STRIKE",
                                  "elapsedMs": -1
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors").isArray());

        given(idempotencyService.execute(
                anyLong(), anyString(), anyBoolean(), anyString(), anyMap(), anyMap(), any(Runnable.class), any()
        )).willThrow(new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED));

        mockMvc.perform(post("/v1/games/1/years/1/festival/matches/200/speed-bell/strikes")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION)
                        .header(IdempotencyKey.HEADER, TEST_IDEMPOTENCY_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "roundId": "501",
                                  "cardId": "1002",
                                  "action": "STRIKE",
                                  "elapsedMs": 500
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("IDEMPOTENCY_KEY_REUSED"));
    }

    @SuppressWarnings("unchecked")
    private void stubIdempotencyPassThrough() {
        given(idempotencyService.execute(
                anyLong(), any(), anyBoolean(), anyString(), anyMap(), anyMap(), any(Runnable.class), any()
        )).willAnswer(invocation -> {
            Supplier<IdempotencyResult<?>> action = invocation.getArgument(7);
            IdempotencyResult<?> raw = action.get();
            JsonNode jsonNode = objectMapper.valueToTree(raw.body());
            return new IdempotencyResult<>(raw.statusCode(), jsonNode);
        });
    }
}
