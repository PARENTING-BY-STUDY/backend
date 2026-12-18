package com.parentingbystudy.backend.festival.bracket.controller;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.parentingbystudy.backend.auth.service.SessionService;
import com.parentingbystudy.backend.festival.bracket.dto.response.FestivalBracketEntrantResponse;
import com.parentingbystudy.backend.festival.bracket.dto.response.FestivalBracketMatchResponse;
import com.parentingbystudy.backend.festival.bracket.dto.response.FestivalBracketResponse;
import com.parentingbystudy.backend.festival.bracket.service.FestivalBracketQueryService;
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

@WebMvcTest(controllers = FestivalBracketController.class)
@Import({SecurityConfig.class, SecurityErrorWriter.class, GlobalExceptionHandler.class})
class FestivalBracketControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private FestivalBracketQueryService festivalBracketQueryService;

    @MockitoBean
    private SessionService sessionService;

    @MockitoBean
    private ResourceAccessService resourceAccessService;

    @MockitoBean
    private IdempotencyService idempotencyService;

    private static final String TEST_AUTHORIZATION = "Bearer festival-bracket-token";

    @BeforeEach
    void authenticateMember() {
        given(sessionService.authenticate("festival-bracket-token"))
                .willReturn(new SessionService.AuthenticatedSession(new MemberPrincipal(10L, null), false));
    }

    @Test
    @DisplayName("인증된 사용자가 토너먼트 대진을 조회하면 200과 명세 형식의 JSON을 반환한다")
    void returns200WithFestivalBracket() throws Exception {
        given(festivalBracketQueryService.getFestivalBracket(10L, 1L, 1))
                .willReturn(new FestivalBracketResponse(
                        "QUARTER_FINAL",
                        List.of(
                                new FestivalBracketEntrantResponse("11", "하나"),
                                new FestivalBracketEntrantResponse("12", "상대 1")
                        ),
                        List.of(
                                new FestivalBracketMatchResponse(
                                        "201",
                                        "QUARTER_FINAL",
                                        List.of("11", "12"),
                                        null
                                )
                        )
                ));

        mockMvc.perform(get("/v1/games/1/years/1/festival/bracket")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.round").value("QUARTER_FINAL"))
                .andExpect(jsonPath("$.entrants.length()").value(2))
                .andExpect(jsonPath("$.entrants[0].entrantId").value("11"))
                .andExpect(jsonPath("$.entrants[0].name").value("하나"))
                .andExpect(jsonPath("$.entrants[1].entrantId").value("12"))
                .andExpect(jsonPath("$.entrants[1].name").value("상대 1"))
                .andExpect(jsonPath("$.matches.length()").value(1))
                .andExpect(jsonPath("$.matches[0].matchId").value("201"))
                .andExpect(jsonPath("$.matches[0].round").value("QUARTER_FINAL"))
                .andExpect(jsonPath("$.matches[0].sides[0]").value("11"))
                .andExpect(jsonPath("$.matches[0].sides[1]").value("12"))
                .andExpect(jsonPath("$.matches[0].winner").value(nullValue()));
    }

    @Test
    @DisplayName("미인증 요청은 401 AUTHENTICATION_REQUIRED를 반환한다")
    void returns401WhenUnauthenticated() throws Exception {
        mockMvc.perform(get("/v1/games/1/years/1/festival/bracket"))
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

        mockMvc.perform(get("/v1/games/1/years/1/festival/bracket")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer expired-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.statusCode").value(401))
                .andExpect(jsonPath("$.businessCode").value("AUTH_TOKEN_EXPIRED"))
                .andExpect(jsonPath("$.message").value("로그인 정보가 만료되었습니다."));
    }

    @Test
    @DisplayName("다른 회원의 딸 조회 시 403 GAME_ACCESS_DENIED를 반환한다")
    void returns403WhenGameAccessDenied() throws Exception {
        given(festivalBracketQueryService.getFestivalBracket(10L, 2L, 1))
                .willThrow(new BusinessException(ErrorCode.GAME_ACCESS_DENIED));

        mockMvc.perform(get("/v1/games/2/years/1/festival/bracket")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.statusCode").value(403))
                .andExpect(jsonPath("$.businessCode").value("GAME_ACCESS_DENIED"))
                .andExpect(jsonPath("$.message").value("다른 회원의 딸에 접근할 수 없습니다."));
    }

    @Test
    @DisplayName("없는 딸 조회 시 404 GAME_NOT_FOUND를 반환한다")
    void returns404WhenGameNotFound() throws Exception {
        given(festivalBracketQueryService.getFestivalBracket(10L, 999L, 1))
                .willThrow(new BusinessException(ErrorCode.GAME_NOT_FOUND));

        mockMvc.perform(get("/v1/games/999/years/1/festival/bracket")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.statusCode").value(404))
                .andExpect(jsonPath("$.businessCode").value("GAME_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("딸 정보를 찾을 수 없습니다."));
    }

    @Test
    @DisplayName("종목 선택 전이면 409 FESTIVAL_BRACKET_NOT_READY를 반환하고 fieldErrors는 생략한다")
    void returns409WhenBracketNotReady() throws Exception {
        given(festivalBracketQueryService.getFestivalBracket(10L, 1L, 1))
                .willThrow(new BusinessException(ErrorCode.FESTIVAL_BRACKET_NOT_READY));

        mockMvc.perform(get("/v1/games/1/years/1/festival/bracket")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.statusCode").value(409))
                .andExpect(jsonPath("$.businessCode").value("FESTIVAL_BRACKET_NOT_READY"))
                .andExpect(jsonPath("$.message").value("아직 종목을 선택하지 않았습니다."))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }

    @Test
    @DisplayName("건너뜀·가출 불참 연도면 409 FESTIVAL_ALREADY_FINISHED를 반환한다")
    void returns409WhenFestivalAlreadyFinished() throws Exception {
        given(festivalBracketQueryService.getFestivalBracket(10L, 1L, 1))
                .willThrow(new BusinessException(ErrorCode.FESTIVAL_ALREADY_FINISHED));

        mockMvc.perform(get("/v1/games/1/years/1/festival/bracket")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.statusCode").value(409))
                .andExpect(jsonPath("$.businessCode").value("FESTIVAL_ALREADY_FINISHED"))
                .andExpect(jsonPath("$.message").value("이미 끝난 수확제입니다."));
    }

    @Test
    @DisplayName("입력 검증 오류 시 400 INVALID_INPUT과 fieldErrors를 반환한다")
    void returns400WithFieldErrorsWhenInvalidInput() throws Exception {
        given(festivalBracketQueryService.getFestivalBracket(10L, 1L, 7))
                .willThrow(new BusinessException(
                        ErrorCode.INVALID_INPUT,
                        List.of(new ErrorResponse.FieldError("year", "1~6 범위여야 합니다."))
                ));

        mockMvc.perform(get("/v1/games/1/years/7/festival/bracket")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.statusCode").value(400))
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("year"));
    }

    @Test
    @DisplayName("경로 변수 타입이 올바르지 않으면 400 INVALID_INPUT과 fieldErrors를 반환한다")
    void returns400WhenPathVariableTypeMismatch() throws Exception {
        mockMvc.perform(get("/v1/games/abc/years/1/festival/bracket")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.statusCode").value(400))
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("gameId"));
    }

    @Test
    @DisplayName("예상하지 못한 오류는 원인을 노출하지 않고 500 INTERNAL_SERVER_ERROR를 반환한다")
    void returns500WithoutExposingCause() throws Exception {
        given(festivalBracketQueryService.getFestivalBracket(10L, 1L, 1))
                .willThrow(new RuntimeException("sensitive db error"));

        mockMvc.perform(get("/v1/games/1/years/1/festival/bracket")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.statusCode").value(500))
                .andExpect(jsonPath("$.businessCode").value("INTERNAL_SERVER_ERROR"))
                .andExpect(jsonPath("$.message").value("서버 내부 오류가 발생했습니다."));
    }
}
