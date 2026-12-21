package com.parentingbystudy.backend.festival.play.controller;

import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.parentingbystudy.backend.auth.service.SessionService;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBingoCellResponse;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBingoContentResponse;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBingoRoundResponse;
import com.parentingbystudy.backend.festival.play.service.SpeedBingoQueryService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.ErrorResponse;
import com.parentingbystudy.backend.global.error.GlobalExceptionHandler;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import com.parentingbystudy.backend.global.security.SecurityConfig;
import com.parentingbystudy.backend.global.security.SecurityErrorWriter;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = SpeedBingoController.class)
@Import({SecurityConfig.class, SecurityErrorWriter.class, GlobalExceptionHandler.class})
class SpeedBingoControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SpeedBingoQueryService speedBingoQueryService;

    @MockitoBean
    private SessionService sessionService;

    @MockitoBean
    private ResourceAccessService resourceAccessService;

    @MockitoBean
    private IdempotencyService idempotencyService;

    private static final String TEST_AUTHORIZATION = "Bearer speed-bingo-token";

    @BeforeEach
    void authenticateMember() {
        given(sessionService.authenticate("speed-bingo-token"))
                .willReturn(new SessionService.AuthenticatedSession(new MemberPrincipal(10L, null), false));
    }

    @Test
    @DisplayName("인증된 사용자가 스피드 빙고 콘텐츠를 조회하면 200과 명세 형식의 JSON을 반환한다")
    void returns200WithSpeedBingoContent() throws Exception {
        given(speedBingoQueryService.getSpeedBingoContent(10L, 1L, 1, 200L))
                .willReturn(new SpeedBingoContentResponse(
                        3,
                        List.of(
                                new SpeedBingoCellResponse("1001", "용어 1", true),
                                new SpeedBingoCellResponse("1002", "용어 2", false)
                        ),
                        new SpeedBingoRoundResponse("502", "설명에 맞는 핵심 용어를 고르세요."),
                        1,
                        0,
                        0
                ));

        mockMvc.perform(get("/v1/games/1/years/1/festival/matches/200/speed-bingo")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.boardSize").value(3))
                .andExpect(jsonPath("$.cells.length()").value(2))
                .andExpect(jsonPath("$.cells[0].cellId").value("1001"))
                .andExpect(jsonPath("$.cells[0].term").value("용어 1"))
                .andExpect(jsonPath("$.cells[0].marked").value(true))
                .andExpect(jsonPath("$.currentRound.roundId").value("502"))
                .andExpect(jsonPath("$.currentRound.text").value("설명에 맞는 핵심 용어를 고르세요."))
                .andExpect(jsonPath("$.answeredCount").value(1))
                .andExpect(jsonPath("$.myLines").value(0))
                .andExpect(jsonPath("$.opponentLines").value(0));
    }

    @Test
    @DisplayName("미인증 요청은 401 AUTHENTICATION_REQUIRED를 반환한다")
    void returns401WhenUnauthenticated() throws Exception {
        mockMvc.perform(get("/v1/games/1/years/1/festival/matches/200/speed-bingo"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.statusCode").value(401))
                .andExpect(jsonPath("$.businessCode").value("AUTHENTICATION_REQUIRED"))
                .andExpect(jsonPath("$.message").value("로그인이 필요합니다."));
    }

    @Test
    @DisplayName("만료된 토큰 요청은 401 AUTH_TOKEN_EXPIRED를 반환한다")
    void returns401WhenTokenExpired() throws Exception {
        given(sessionService.authenticate("expired-token"))
                .willThrow(new BusinessException(ErrorCode.AUTH_TOKEN_EXPIRED));

        mockMvc.perform(get("/v1/games/1/years/1/festival/matches/200/speed-bingo")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer expired-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.statusCode").value(401))
                .andExpect(jsonPath("$.businessCode").value("AUTH_TOKEN_EXPIRED"))
                .andExpect(jsonPath("$.message").value("로그인 정보가 만료되었습니다."));
    }

    @Test
    @DisplayName("다른 회원의 딸 조회 시 403 GAME_ACCESS_DENIED를 반환한다")
    void returns403WhenGameAccessDenied() throws Exception {
        given(speedBingoQueryService.getSpeedBingoContent(10L, 2L, 1, 200L))
                .willThrow(new BusinessException(ErrorCode.GAME_ACCESS_DENIED));

        mockMvc.perform(get("/v1/games/2/years/1/festival/matches/200/speed-bingo")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.statusCode").value(403))
                .andExpect(jsonPath("$.businessCode").value("GAME_ACCESS_DENIED"))
                .andExpect(jsonPath("$.message").value("다른 회원의 딸에 접근할 수 없습니다."));
    }

    @Test
    @DisplayName("없는 딸 조회 시 404 GAME_NOT_FOUND를 반환한다")
    void returns404WhenGameNotFound() throws Exception {
        given(speedBingoQueryService.getSpeedBingoContent(10L, 999L, 1, 200L))
                .willThrow(new BusinessException(ErrorCode.GAME_NOT_FOUND));

        mockMvc.perform(get("/v1/games/999/years/1/festival/matches/200/speed-bingo")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.statusCode").value(404))
                .andExpect(jsonPath("$.businessCode").value("GAME_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("딸 정보를 찾을 수 없습니다."));
    }

    @Test
    @DisplayName("없는 경기 조회 시 404 MATCH_NOT_FOUND를 반환한다")
    void returns404WhenMatchNotFound() throws Exception {
        given(speedBingoQueryService.getSpeedBingoContent(10L, 1L, 1, 999L))
                .willThrow(new BusinessException(ErrorCode.MATCH_NOT_FOUND));

        mockMvc.perform(get("/v1/games/1/years/1/festival/matches/999/speed-bingo")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.statusCode").value(404))
                .andExpect(jsonPath("$.businessCode").value("MATCH_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("경기를 찾을 수 없습니다."));
    }

    @Test
    @DisplayName("종목 미선택·준비 중·진행 불가·종료 경기는 각각 명세된 409 코드를 반환한다")
    void returns409ForFestivalConflictStates() throws Exception {
        given(speedBingoQueryService.getSpeedBingoContent(10L, 1L, 1, 200L))
                .willThrow(new BusinessException(ErrorCode.FESTIVAL_EVENT_NOT_SELECTED));
        mockMvc.perform(get("/v1/games/1/years/1/festival/matches/200/speed-bingo")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.statusCode").value(409))
                .andExpect(jsonPath("$.businessCode").value("FESTIVAL_EVENT_NOT_SELECTED"))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());

        given(speedBingoQueryService.getSpeedBingoContent(10L, 1L, 1, 201L))
                .willThrow(new BusinessException(ErrorCode.FESTIVAL_CONTENT_NOT_READY));
        mockMvc.perform(get("/v1/games/1/years/1/festival/matches/201/speed-bingo")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("FESTIVAL_CONTENT_NOT_READY"));

        given(speedBingoQueryService.getSpeedBingoContent(10L, 1L, 1, 202L))
                .willThrow(new BusinessException(ErrorCode.MATCH_NOT_PLAYABLE));
        mockMvc.perform(get("/v1/games/1/years/1/festival/matches/202/speed-bingo")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("MATCH_NOT_PLAYABLE"));

        given(speedBingoQueryService.getSpeedBingoContent(10L, 1L, 1, 203L))
                .willThrow(new BusinessException(ErrorCode.MATCH_ALREADY_FINISHED));
        mockMvc.perform(get("/v1/games/1/years/1/festival/matches/203/speed-bingo")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("MATCH_ALREADY_FINISHED"));
    }

    @Test
    @DisplayName("콘텐츠 생성 최종 실패 시 503 AI_SERVICE_UNAVAILABLE을 반환한다")
    void returns503WhenAiContentFailed() throws Exception {
        given(speedBingoQueryService.getSpeedBingoContent(10L, 1L, 1, 200L))
                .willThrow(new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE));

        mockMvc.perform(get("/v1/games/1/years/1/festival/matches/200/speed-bingo")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.statusCode").value(503))
                .andExpect(jsonPath("$.businessCode").value("AI_SERVICE_UNAVAILABLE"))
                .andExpect(jsonPath("$.message").value("AI 응답을 받지 못했습니다. 잠시 후 다시 시도해 주세요."));
    }

    @Test
    @DisplayName("경로 변수 검증 오류 및 타입 오류 시 400 INVALID_INPUT과 fieldErrors를 반환한다")
    void returns400WhenPathVariableInvalid() throws Exception {
        given(speedBingoQueryService.getSpeedBingoContent(10L, 1L, 1, 0L))
                .willThrow(new BusinessException(
                        ErrorCode.INVALID_INPUT,
                        List.of(new ErrorResponse.FieldError("matchId", "1 이상의 정수여야 합니다."))
                ));

        mockMvc.perform(get("/v1/games/1/years/1/festival/matches/0/speed-bingo")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.statusCode").value(400))
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("matchId"));

        mockMvc.perform(get("/v1/games/1/years/1/festival/matches/abc/speed-bingo")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.statusCode").value(400))
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("matchId"));
    }

    @Test
    @DisplayName("예상하지 못한 오류는 원인을 노출하지 않고 500 INTERNAL_SERVER_ERROR를 반환한다")
    void returns500WithoutExposingCause() throws Exception {
        given(speedBingoQueryService.getSpeedBingoContent(10L, 1L, 1, 200L))
                .willThrow(new RuntimeException("sensitive db error"));

        mockMvc.perform(get("/v1/games/1/years/1/festival/matches/200/speed-bingo")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.statusCode").value(500))
                .andExpect(jsonPath("$.businessCode").value("INTERNAL_SERVER_ERROR"))
                .andExpect(jsonPath("$.message").value("서버 내부 오류가 발생했습니다."));
    }
}
