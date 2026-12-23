package com.parentingbystudy.backend.debug.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.parentingbystudy.backend.auth.service.SessionService;
import com.parentingbystudy.backend.debug.dto.request.DebugFestivalRunRequest;
import com.parentingbystudy.backend.debug.service.DebugFestivalRunService;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

@WebMvcTest(controllers = DebugFestivalRunController.class)
@Import({SecurityConfig.class, SecurityErrorWriter.class, GlobalExceptionHandler.class})
@TestPropertySource(properties = {
        "app.debug.enabled=true",
        "app.debug.admin-emails=admin@example.com"
})
class DebugFestivalRunControllerTest {

    private static final String ADMIN_AUTHORIZATION = "Bearer admin-token";
    private static final String USER_AUTHORIZATION = "Bearer user-token";
    private static final String VALID_KEY = "44444444-4444-4444-8444-444444444444";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private DebugFestivalRunService service;

    @MockitoBean
    private SessionService sessionService;

    @MockitoBean
    private ResourceAccessService resourceAccessService;

    @MockitoBean
    private IdempotencyService idempotencyService;

    @BeforeEach
    void setUp() {
        given(sessionService.authenticate("admin-token"))
                .willReturn(new SessionService.AuthenticatedSession(
                        new MemberPrincipal(1L, "admin@example.com"), false));
        given(sessionService.authenticate("user-token"))
                .willReturn(new SessionService.AuthenticatedSession(
                        new MemberPrincipal(2L, "user@example.com"), false));
    }

    @Test
    @DisplayName("관리자가 유효한 종목으로 요청하면 200과 eventKind, status를 반환한다")
    void returns200WhenValidRequest() throws Exception {
        given(service.runFestival(eq(1L), eq(11L), eq(VALID_KEY), eq(new DebugFestivalRunRequest(FestivalEventKind.PINPOINT))))
                .willReturn(new IdempotencyResult<>(200,
                        objectMapper.readTree("{\"eventKind\":\"PINPOINT\",\"status\":\"IN_PROGRESS\"}")));

        mockMvc.perform(post("/v1/debug/games/11/festival-runs")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTHORIZATION)
                        .header(IdempotencyKey.HEADER, VALID_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"eventKind\":\"PINPOINT\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventKind").value("PINPOINT"))
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));
    }

    @Test
    @DisplayName("허용되지 않은 eventKind면 400 INVALID_INPUT과 fieldErrors를 반환한다")
    void returns400WhenInvalidEventKind() throws Exception {
        mockMvc.perform(post("/v1/debug/games/11/festival-runs")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTHORIZATION)
                        .header(IdempotencyKey.HEADER, VALID_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"eventKind\":\"INVALID_EVENT\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.statusCode").value(400))
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("eventKind"));
    }

    @Test
    @DisplayName("Idempotency-Key가 누락되면 400 INVALID_INPUT과 fieldErrors를 반환한다")
    void returns400WhenIdempotencyKeyMissing() throws Exception {
        mockMvc.perform(post("/v1/debug/games/11/festival-runs")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTHORIZATION)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"eventKind\":\"PINPOINT\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.statusCode").value(400))
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("Idempotency-Key"));
    }

    @Test
    @DisplayName("Idempotency-Key 형식이 잘못되면 400 INVALID_INPUT과 fieldErrors를 반환한다")
    void returns400WhenIdempotencyKeyMalformed() throws Exception {
        mockMvc.perform(post("/v1/debug/games/11/festival-runs")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTHORIZATION)
                        .header(IdempotencyKey.HEADER, "not-a-uuid")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"eventKind\":\"PINPOINT\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.statusCode").value(400))
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("Idempotency-Key"));
    }

    @Test
    @DisplayName("미인증 요청은 401 AUTHENTICATION_REQUIRED를 반환한다")
    void returns401WhenUnauthenticated() throws Exception {
        mockMvc.perform(post("/v1/debug/games/11/festival-runs")
                        .header(IdempotencyKey.HEADER, VALID_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"eventKind\":\"PINPOINT\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.statusCode").value(401))
                .andExpect(jsonPath("$.businessCode").value("AUTHENTICATION_REQUIRED"));
    }

    @Test
    @DisplayName("만료된 토큰이면 401 AUTH_TOKEN_EXPIRED를 반환한다")
    void returns401WhenTokenExpired() throws Exception {
        given(sessionService.authenticate("expired-token"))
                .willThrow(new BusinessException(ErrorCode.AUTH_TOKEN_EXPIRED));

        mockMvc.perform(post("/v1/debug/games/11/festival-runs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer expired-token")
                        .header(IdempotencyKey.HEADER, VALID_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"eventKind\":\"PINPOINT\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.statusCode").value(401))
                .andExpect(jsonPath("$.businessCode").value("AUTH_TOKEN_EXPIRED"));
    }

    @Test
    @DisplayName("개발자 권한이 없는 일반 회원은 403 DEVELOPER_ONLY를 반환한다")
    void returns403WhenNotDeveloper() throws Exception {
        mockMvc.perform(post("/v1/debug/games/11/festival-runs")
                        .header(HttpHeaders.AUTHORIZATION, USER_AUTHORIZATION)
                        .header(IdempotencyKey.HEADER, VALID_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"eventKind\":\"PINPOINT\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.statusCode").value(403))
                .andExpect(jsonPath("$.businessCode").value("DEVELOPER_ONLY"));
    }

    @Test
    @DisplayName("10월이 아니면 409 FESTIVAL_NOT_OPEN을 반환한다")
    void returns409WhenFestivalNotOpen() throws Exception {
        given(service.runFestival(eq(1L), eq(11L), eq(VALID_KEY), any()))
                .willThrow(new BusinessException(ErrorCode.FESTIVAL_NOT_OPEN));

        mockMvc.perform(post("/v1/debug/games/11/festival-runs")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTHORIZATION)
                        .header(IdempotencyKey.HEADER, VALID_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"eventKind\":\"PINPOINT\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.statusCode").value(409))
                .andExpect(jsonPath("$.businessCode").value("FESTIVAL_NOT_OPEN"));
    }

    @Test
    @DisplayName("AI 서비스 불가 시 503 AI_SERVICE_UNAVAILABLE를 반환한다")
    void returns503WhenAiUnavailable() throws Exception {
        given(service.runFestival(eq(1L), eq(11L), eq(VALID_KEY), any()))
                .willThrow(new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE));

        mockMvc.perform(post("/v1/debug/games/11/festival-runs")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTHORIZATION)
                        .header(IdempotencyKey.HEADER, VALID_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"eventKind\":\"PINPOINT\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.statusCode").value(503))
                .andExpect(jsonPath("$.businessCode").value("AI_SERVICE_UNAVAILABLE"));
    }

    @Test
    @DisplayName("예상하지 못한 오류는 원인을 숨기고 500 INTERNAL_SERVER_ERROR를 반환한다")
    void returns500WhenUnexpectedError() throws Exception {
        given(service.runFestival(eq(1L), eq(11L), eq(VALID_KEY), any()))
                .willThrow(new RuntimeException("sensitive internal detail"));

        mockMvc.perform(post("/v1/debug/games/11/festival-runs")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTHORIZATION)
                        .header(IdempotencyKey.HEADER, VALID_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"eventKind\":\"PINPOINT\"}"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.statusCode").value(500))
                .andExpect(jsonPath("$.businessCode").value("INTERNAL_SERVER_ERROR"))
                .andExpect(jsonPath("$.message").value("서버 내부 오류가 발생했습니다."));
    }
}
