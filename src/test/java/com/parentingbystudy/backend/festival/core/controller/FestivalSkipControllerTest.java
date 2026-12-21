package com.parentingbystudy.backend.festival.core.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.parentingbystudy.backend.auth.service.SessionService;
import com.parentingbystudy.backend.festival.core.dto.response.FestivalSkipResponse;
import com.parentingbystudy.backend.festival.core.service.FestivalEventQueryService;
import com.parentingbystudy.backend.festival.core.service.FestivalSelectionService;
import com.parentingbystudy.backend.festival.core.service.FestivalSkipService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.GlobalExceptionHandler;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import com.parentingbystudy.backend.global.security.SecurityConfig;
import com.parentingbystudy.backend.global.security.SecurityErrorWriter;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@WebMvcTest(controllers = FestivalEventController.class)
@Import({SecurityConfig.class, SecurityErrorWriter.class, GlobalExceptionHandler.class})
class FestivalSkipControllerTest {

    private static final String TEST_AUTHORIZATION = "Bearer festival-skip-token";
    private static final String VALID_IDEMPOTENCY_KEY = "22222222-2222-4222-8222-222222222222";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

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

    @BeforeEach
    void setUp() {
        given(sessionService.authenticate("festival-skip-token"))
                .willReturn(new SessionService.AuthenticatedSession(new MemberPrincipal(10L, null), false));

        given(idempotencyService.execute(
                anyLong(), any(), anyBoolean(), anyString(), any(), any(), any(Runnable.class), any()
        )).willAnswer(invocation -> {
            String header = invocation.getArgument(1);
            boolean required = invocation.getArgument(2);
            IdempotencyKey.parse(header, required);

            Runnable authorize = invocation.getArgument(6);
            authorize.run();
            @SuppressWarnings("unchecked")
            Supplier<IdempotencyResult<?>> action = invocation.getArgument(7);
            IdempotencyResult<?> raw = action.get();
            JsonNode body = raw.body() == null ? null : objectMapper.valueToTree(raw.body());
            return new IdempotencyResult<>(raw.statusCode(), body, raw.headers());
        });
    }

    @Test
    @DisplayName("유효한 요청으로 수확제를 건너뛰면 200과 year, skipped, nextMonth를 반환한다")
    void returns200WhenSkipSucceeds() throws Exception {
        given(festivalSkipService.skipFestival(10L, 1L, 1))
                .willReturn(new FestivalSkipResponse(1, true, 11));

        mockMvc.perform(post("/v1/games/1/years/1/festival/skips")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION)
                        .header(IdempotencyKey.HEADER, VALID_IDEMPOTENCY_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.year").value(1))
                .andExpect(jsonPath("$.skipped").value(true))
                .andExpect(jsonPath("$.nextMonth").value(11));
    }

    @Test
    @DisplayName("Idempotency-Key 헤더가 없으면 400 INVALID_INPUT과 fieldErrors를 반환한다")
    void returns400WhenIdempotencyKeyMissing() throws Exception {
        mockMvc.perform(post("/v1/games/1/years/1/festival/skips")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.statusCode").value(400))
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("Idempotency-Key"));
    }

    @Test
    @DisplayName("미인증 요청은 401 AUTHENTICATION_REQUIRED를 반환한다")
    void returns401WhenUnauthenticated() throws Exception {
        mockMvc.perform(post("/v1/games/1/years/1/festival/skips")
                        .header(IdempotencyKey.HEADER, VALID_IDEMPOTENCY_KEY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.statusCode").value(401))
                .andExpect(jsonPath("$.businessCode").value("AUTHENTICATION_REQUIRED"));
    }

    @Test
    @DisplayName("만료된 토큰이면 401 AUTH_TOKEN_EXPIRED를 반환한다")
    void returns401WhenTokenExpired() throws Exception {
        given(sessionService.authenticate("expired-token"))
                .willThrow(new BusinessException(ErrorCode.AUTH_TOKEN_EXPIRED));

        mockMvc.perform(post("/v1/games/1/years/1/festival/skips")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer expired-token")
                        .header(IdempotencyKey.HEADER, VALID_IDEMPOTENCY_KEY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.statusCode").value(401))
                .andExpect(jsonPath("$.businessCode").value("AUTH_TOKEN_EXPIRED"));
    }

    @Test
    @DisplayName("다른 회원의 딸에 요청하면 403 GAME_ACCESS_DENIED를 반환한다")
    void returns403WhenGameAccessDenied() throws Exception {
        willThrow(new BusinessException(ErrorCode.GAME_ACCESS_DENIED))
                .given(resourceAccessService).requireGame(10L, 2L);

        mockMvc.perform(post("/v1/games/2/years/1/festival/skips")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION)
                        .header(IdempotencyKey.HEADER, VALID_IDEMPOTENCY_KEY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.statusCode").value(403))
                .andExpect(jsonPath("$.businessCode").value("GAME_ACCESS_DENIED"));
    }

    @Test
    @DisplayName("존재하지 않는 딸이면 404 GAME_NOT_FOUND를 반환한다")
    void returns404WhenGameNotFound() throws Exception {
        willThrow(new BusinessException(ErrorCode.GAME_NOT_FOUND))
                .given(resourceAccessService).requireGame(10L, 999L);

        mockMvc.perform(post("/v1/games/999/years/1/festival/skips")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION)
                        .header(IdempotencyKey.HEADER, VALID_IDEMPOTENCY_KEY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.statusCode").value(404))
                .andExpect(jsonPath("$.businessCode").value("GAME_NOT_FOUND"));
    }

    @Test
    @DisplayName("이미 종목을 선택한 수확제는 409 FESTIVAL_ALREADY_STARTED를 반환한다")
    void returns409WhenFestivalAlreadyStarted() throws Exception {
        given(festivalSkipService.skipFestival(10L, 1L, 1))
                .willThrow(new BusinessException(ErrorCode.FESTIVAL_ALREADY_STARTED));

        mockMvc.perform(post("/v1/games/1/years/1/festival/skips")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION)
                        .header(IdempotencyKey.HEADER, VALID_IDEMPOTENCY_KEY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.statusCode").value(409))
                .andExpect(jsonPath("$.businessCode").value("FESTIVAL_ALREADY_STARTED"))
                .andExpect(jsonPath("$.message").value("이미 시작한 수확제는 건너뛸 수 없습니다. 경기를 기권해 주세요."))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }

    @Test
    @DisplayName("이미 끝난 수확제는 409 FESTIVAL_ALREADY_FINISHED를 반환한다")
    void returns409WhenFestivalAlreadyFinished() throws Exception {
        given(festivalSkipService.skipFestival(10L, 1L, 1))
                .willThrow(new BusinessException(ErrorCode.FESTIVAL_ALREADY_FINISHED));

        mockMvc.perform(post("/v1/games/1/years/1/festival/skips")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION)
                        .header(IdempotencyKey.HEADER, VALID_IDEMPOTENCY_KEY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.statusCode").value(409))
                .andExpect(jsonPath("$.businessCode").value("FESTIVAL_ALREADY_FINISHED"))
                .andExpect(jsonPath("$.message").value("이미 끝난 수확제입니다."));
    }

    @Test
    @DisplayName("10월이 아니면 409 FESTIVAL_NOT_OPEN을 반환한다")
    void returns409WhenFestivalNotOpen() throws Exception {
        given(festivalSkipService.skipFestival(10L, 1L, 1))
                .willThrow(new BusinessException(ErrorCode.FESTIVAL_NOT_OPEN));

        mockMvc.perform(post("/v1/games/1/years/1/festival/skips")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION)
                        .header(IdempotencyKey.HEADER, VALID_IDEMPOTENCY_KEY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.statusCode").value(409))
                .andExpect(jsonPath("$.businessCode").value("FESTIVAL_NOT_OPEN"))
                .andExpect(jsonPath("$.message").value("지금은 수확제 기간이 아닙니다."));
    }

    @Test
    @DisplayName("같은 멱등성 키로 다른 내용을 보내면 409 IDEMPOTENCY_KEY_REUSED를 반환한다")
    void returns409WhenIdempotencyKeyReused() throws Exception {
        given(idempotencyService.execute(
                anyLong(), any(), anyBoolean(), anyString(), any(), any(), any(Runnable.class), any()
        )).willThrow(new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED));

        mockMvc.perform(post("/v1/games/1/years/1/festival/skips")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION)
                        .header(IdempotencyKey.HEADER, VALID_IDEMPOTENCY_KEY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.statusCode").value(409))
                .andExpect(jsonPath("$.businessCode").value("IDEMPOTENCY_KEY_REUSED"))
                .andExpect(jsonPath("$.message").value("같은 요청 키로 다른 내용을 보냈습니다."));
    }

    @Test
    @DisplayName("예상하지 못한 오류는 원인을 숨기고 500 INTERNAL_SERVER_ERROR를 반환한다")
    void returns500WhenUnexpectedErrorOccurs() throws Exception {
        given(festivalSkipService.skipFestival(10L, 1L, 1))
                .willThrow(new RuntimeException("internal sensitive error"));

        mockMvc.perform(post("/v1/games/1/years/1/festival/skips")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION)
                        .header(IdempotencyKey.HEADER, VALID_IDEMPOTENCY_KEY))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.statusCode").value(500))
                .andExpect(jsonPath("$.businessCode").value("INTERNAL_SERVER_ERROR"))
                .andExpect(jsonPath("$.message").value("서버 내부 오류가 발생했습니다."));
    }
}
