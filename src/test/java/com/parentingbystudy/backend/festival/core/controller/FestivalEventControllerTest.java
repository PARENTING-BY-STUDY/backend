package com.parentingbystudy.backend.festival.core.controller;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.parentingbystudy.backend.auth.service.SessionService;
import com.parentingbystudy.backend.festival.core.dto.response.FestivalEventItemResponse;
import com.parentingbystudy.backend.festival.core.dto.response.FestivalEventsResponse;
import com.parentingbystudy.backend.festival.core.dto.response.FestivalResultResponse;
import com.parentingbystudy.backend.festival.core.service.FestivalEventQueryService;
import com.parentingbystudy.backend.festival.core.service.FestivalSelectionService;
import com.parentingbystudy.backend.festival.core.service.FestivalSkipService;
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

@WebMvcTest(controllers = FestivalEventController.class)
@Import({SecurityConfig.class, SecurityErrorWriter.class, GlobalExceptionHandler.class})
class FestivalEventControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private FestivalEventQueryService festivalEventQueryService;

    @MockitoBean
    private FestivalSelectionService festivalSelectionService;

    @MockitoBean
    private FestivalSkipService festivalSkipService;

    @MockitoBean
    private SessionService sessionService;

    @MockitoBean
    private ResourceAccessService resourceAccessService;

    @MockitoBean
    private IdempotencyService idempotencyService;

    private static final String TEST_AUTHORIZATION = "Bearer festival-test-token";

    private static final List<FestivalEventItemResponse> FOUR_EVENTS = List.of(
            new FestivalEventItemResponse("SPEED_BINGO", "스피드 빙고"),
            new FestivalEventItemResponse("PINPOINT", "핀포인트"),
            new FestivalEventItemResponse("SPEED_BELL", "스피드벨"),
            new FestivalEventItemResponse("WORD_PUZZLE", "워드 퍼즐")
    );

    @BeforeEach
    void authenticateMember() {
        given(sessionService.authenticate("festival-test-token"))
                .willReturn(new SessionService.AuthenticatedSession(new MemberPrincipal(10L, null), false));
    }

    @Test
    @DisplayName("인증된 사용자가 수확제 종목을 조회하면 200과 명세 형식의 JSON을 반환한다")
    void returns200WithFestivalEvents() throws Exception {
        given(festivalEventQueryService.getFestivalEvents(10L, 1L, 1))
                .willReturn(new FestivalEventsResponse(
                        "NOT_SELECTED",
                        true,
                        FOUR_EVENTS,
                        null,
                        null,
                        null,
                        null
                ));

        mockMvc.perform(get("/v1/games/1/years/1/festival/events")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.festivalState").value("NOT_SELECTED"))
                .andExpect(jsonPath("$.eligible").value(true))
                .andExpect(jsonPath("$.events.length()").value(4))
                .andExpect(jsonPath("$.events[0].eventType").value("SPEED_BINGO"))
                .andExpect(jsonPath("$.events[0].name").value("스피드 빙고"))
                .andExpect(jsonPath("$.selectedEvent").value(nullValue()))
                .andExpect(jsonPath("$.contentState").value(nullValue()))
                .andExpect(jsonPath("$.failureReason").value(nullValue()))
                .andExpect(jsonPath("$.result").value(nullValue()));
    }

    @Test
    @DisplayName("완료된 수확제는 result 객체를 포함해 200으로 반환한다")
    void returns200WithCompletedResult() throws Exception {
        given(festivalEventQueryService.getFestivalEvents(10L, 1L, 1))
                .willReturn(new FestivalEventsResponse(
                        "COMPLETED",
                        true,
                        FOUR_EVENTS,
                        "SPEED_BINGO",
                        "READY",
                        null,
                        new FestivalResultResponse("CHAMPION", "S", "KNOWLEDGE", 3, 600, 11)
                ));

        mockMvc.perform(get("/v1/games/1/years/1/festival/events")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.festivalState").value("COMPLETED"))
                .andExpect(jsonPath("$.selectedEvent").value("SPEED_BINGO"))
                .andExpect(jsonPath("$.contentState").value("READY"))
                .andExpect(jsonPath("$.result.place").value("CHAMPION"))
                .andExpect(jsonPath("$.result.grade").value("S"))
                .andExpect(jsonPath("$.result.stat").value("KNOWLEDGE"))
                .andExpect(jsonPath("$.result.statBonus").value(3))
                .andExpect(jsonPath("$.result.gold").value(600))
                .andExpect(jsonPath("$.result.nextMonth").value(11));
    }

    @Test
    @DisplayName("미인증 요청은 401 AUTHENTICATION_REQUIRED를 반환한다")
    void returns401WhenUnauthenticated() throws Exception {
        mockMvc.perform(get("/v1/games/1/years/1/festival/events"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.statusCode").value(401))
                .andExpect(jsonPath("$.businessCode").value("AUTHENTICATION_REQUIRED"))
                .andExpect(jsonPath("$.message").value("로그인이 필요합니다."));
    }

    @Test
    @DisplayName("다른 회원의 딸 조회 시 403 GAME_ACCESS_DENIED를 반환한다")
    void returns403WhenGameAccessDenied() throws Exception {
        given(festivalEventQueryService.getFestivalEvents(10L, 2L, 1))
                .willThrow(new BusinessException(ErrorCode.GAME_ACCESS_DENIED));

        mockMvc.perform(get("/v1/games/2/years/1/festival/events")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.statusCode").value(403))
                .andExpect(jsonPath("$.businessCode").value("GAME_ACCESS_DENIED"))
                .andExpect(jsonPath("$.message").value("다른 회원의 딸에 접근할 수 없습니다."));
    }

    @Test
    @DisplayName("존재하지 않는 딸 조회 시 404 GAME_NOT_FOUND를 반환한다")
    void returns404WhenGameNotFound() throws Exception {
        given(festivalEventQueryService.getFestivalEvents(10L, 999L, 1))
                .willThrow(new BusinessException(ErrorCode.GAME_NOT_FOUND));

        mockMvc.perform(get("/v1/games/999/years/1/festival/events")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.statusCode").value(404))
                .andExpect(jsonPath("$.businessCode").value("GAME_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("딸 정보를 찾을 수 없습니다."));
    }

    @Test
    @DisplayName("수확제 기간이 아니면 409 FESTIVAL_NOT_OPEN을 반환하고 fieldErrors는 생략한다")
    void returns409WhenFestivalNotOpen() throws Exception {
        given(festivalEventQueryService.getFestivalEvents(10L, 1L, 1))
                .willThrow(new BusinessException(ErrorCode.FESTIVAL_NOT_OPEN));

        mockMvc.perform(get("/v1/games/1/years/1/festival/events")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.statusCode").value(409))
                .andExpect(jsonPath("$.businessCode").value("FESTIVAL_NOT_OPEN"))
                .andExpect(jsonPath("$.message").value("지금은 수확제 기간이 아닙니다."))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }

    @Test
    @DisplayName("입력 검증 오류 시 400 INVALID_INPUT과 fieldErrors를 반환한다")
    void returns400WithFieldErrorsWhenInvalidInput() throws Exception {
        given(festivalEventQueryService.getFestivalEvents(10L, 1L, 7))
                .willThrow(new BusinessException(
                        ErrorCode.INVALID_INPUT,
                        List.of(new ErrorResponse.FieldError("year", "1~6 범위여야 합니다."))
                ));

        mockMvc.perform(get("/v1/games/1/years/7/festival/events")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.statusCode").value(400))
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("year"));
    }

    @Test
    @DisplayName("경로 변수 타입이 올바르지 않으면 400 INVALID_INPUT과 fieldErrors를 반환한다")
    void returns400WhenPathVariableTypeMismatch() throws Exception {
        mockMvc.perform(get("/v1/games/abc/years/1/festival/events")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.statusCode").value(400))
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("gameId"));
    }

    @Test
    @DisplayName("예상하지 못한 오류는 원인을 노출하지 않고 500 INTERNAL_SERVER_ERROR를 반환한다")
    void returns500WithoutExposingCause() throws Exception {
        given(festivalEventQueryService.getFestivalEvents(10L, 1L, 1))
                .willThrow(new RuntimeException("sensitive db message"));

        mockMvc.perform(get("/v1/games/1/years/1/festival/events")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.statusCode").value(500))
                .andExpect(jsonPath("$.businessCode").value("INTERNAL_SERVER_ERROR"))
                .andExpect(jsonPath("$.message").value("서버 내부 오류가 발생했습니다."));
    }
}
