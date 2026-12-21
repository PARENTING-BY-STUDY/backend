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
import com.parentingbystudy.backend.festival.core.dto.response.FestivalSelectionResponse;
import com.parentingbystudy.backend.festival.core.service.FestivalEventQueryService;
import com.parentingbystudy.backend.festival.core.service.FestivalSelectionService;
import com.parentingbystudy.backend.festival.core.service.FestivalSkipService;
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

@WebMvcTest(controllers = FestivalEventController.class)
@Import({SecurityConfig.class, SecurityErrorWriter.class, GlobalExceptionHandler.class})
class FestivalSelectionControllerTest {

    private static final String TEST_AUTHORIZATION = "Bearer festival-select-token";
    private static final String VALID_IDEMPOTENCY_KEY = "11111111-1111-4111-8111-111111111111";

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
        given(sessionService.authenticate("festival-select-token"))
                .willReturn(new SessionService.AuthenticatedSession(new MemberPrincipal(10L, null), false));

        given(idempotencyService.execute(
                anyLong(), any(), anyBoolean(), anyString(), any(), any(), any(Runnable.class), any()
        )).willAnswer(invocation -> {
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
    @DisplayName("유효한 요청으로 종목을 선택하면 200과 year, selectedEvent, contentState를 반환한다")
    void returns200WhenSelectionSucceeds() throws Exception {
        given(festivalSelectionService.selectEvent(10L, 1L, 1, "SPEED_BINGO"))
                .willReturn(new FestivalSelectionResponse(1, "SPEED_BINGO", "PROCESSING"));

        mockMvc.perform(post("/v1/games/1/years/1/festival/selections")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION)
                        .header(IdempotencyKey.HEADER, VALID_IDEMPOTENCY_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "eventType": "SPEED_BINGO"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.year").value(1))
                .andExpect(jsonPath("$.selectedEvent").value("SPEED_BINGO"))
                .andExpect(jsonPath("$.contentState").value("PROCESSING"));
    }

    @Test
    @DisplayName("Idempotency-Key 헤더가 없으면 400 INVALID_INPUT과 fieldErrors를 반환한다")
    void returns400WhenIdempotencyKeyMissing() throws Exception {
        mockMvc.perform(post("/v1/games/1/years/1/festival/selections")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "eventType": "SPEED_BINGO"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.statusCode").value(400))
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("Idempotency-Key"));
    }

    @Test
    @DisplayName("eventType이 비어 있으면 400 INVALID_INPUT과 fieldErrors를 반환한다")
    void returns400WhenEventTypeBlank() throws Exception {
        mockMvc.perform(post("/v1/games/1/years/1/festival/selections")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION)
                        .header(IdempotencyKey.HEADER, VALID_IDEMPOTENCY_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "eventType": ""
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.statusCode").value(400))
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("eventType"));
    }

    @Test
    @DisplayName("허용되지 않은 eventType이면 400 INVALID_INPUT과 fieldErrors를 반환한다")
    void returns400WhenEventTypeUnsupported() throws Exception {
        given(festivalSelectionService.selectEvent(10L, 1L, 1, "INVALID_EVENT"))
                .willThrow(new BusinessException(
                        ErrorCode.INVALID_INPUT,
                        List.of(new ErrorResponse.FieldError("eventType", "허용되지 않은 종목입니다."))
                ));

        mockMvc.perform(post("/v1/games/1/years/1/festival/selections")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION)
                        .header(IdempotencyKey.HEADER, VALID_IDEMPOTENCY_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "eventType": "INVALID_EVENT"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.statusCode").value(400))
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("eventType"));
    }

    @Test
    @DisplayName("미인증 요청은 401 AUTHENTICATION_REQUIRED를 반환한다")
    void returns401WhenUnauthenticated() throws Exception {
        mockMvc.perform(post("/v1/games/1/years/1/festival/selections")
                        .header(IdempotencyKey.HEADER, VALID_IDEMPOTENCY_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "eventType": "SPEED_BINGO"
                                }
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.statusCode").value(401))
                .andExpect(jsonPath("$.businessCode").value("AUTHENTICATION_REQUIRED"));
    }

    @Test
    @DisplayName("다른 회원의 딸에 요청하면 403 GAME_ACCESS_DENIED를 반환한다")
    void returns403WhenGameAccessDenied() throws Exception {
        willThrow(new BusinessException(ErrorCode.GAME_ACCESS_DENIED))
                .given(resourceAccessService).requireGame(10L, 2L);

        mockMvc.perform(post("/v1/games/2/years/1/festival/selections")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION)
                        .header(IdempotencyKey.HEADER, VALID_IDEMPOTENCY_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "eventType": "SPEED_BINGO"
                                }
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.statusCode").value(403))
                .andExpect(jsonPath("$.businessCode").value("GAME_ACCESS_DENIED"));
    }

    @Test
    @DisplayName("존재하지 않는 딸이면 404 GAME_NOT_FOUND를 반환한다")
    void returns404WhenGameNotFound() throws Exception {
        willThrow(new BusinessException(ErrorCode.GAME_NOT_FOUND))
                .given(resourceAccessService).requireGame(10L, 999L);

        mockMvc.perform(post("/v1/games/999/years/1/festival/selections")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION)
                        .header(IdempotencyKey.HEADER, VALID_IDEMPOTENCY_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "eventType": "SPEED_BINGO"
                                }
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.statusCode").value(404))
                .andExpect(jsonPath("$.businessCode").value("GAME_NOT_FOUND"));
    }

    @Test
    @DisplayName("이미 종목을 선택했으면 409 FESTIVAL_EVENT_ALREADY_SELECTED를 반환한다")
    void returns409WhenEventAlreadySelected() throws Exception {
        given(festivalSelectionService.selectEvent(10L, 1L, 1, "PINPOINT"))
                .willThrow(new BusinessException(ErrorCode.FESTIVAL_EVENT_ALREADY_SELECTED));

        mockMvc.perform(post("/v1/games/1/years/1/festival/selections")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION)
                        .header(IdempotencyKey.HEADER, VALID_IDEMPOTENCY_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "eventType": "PINPOINT"
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.statusCode").value(409))
                .andExpect(jsonPath("$.businessCode").value("FESTIVAL_EVENT_ALREADY_SELECTED"))
                .andExpect(jsonPath("$.message").value("이미 종목을 선택했습니다."))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }

    @Test
    @DisplayName("같은 멱등성 키로 다른 내용을 보내면 409 IDEMPOTENCY_KEY_REUSED를 반환한다")
    void returns409WhenIdempotencyKeyReused() throws Exception {
        given(idempotencyService.execute(
                anyLong(), any(), anyBoolean(), anyString(), any(), any(), any(Runnable.class), any()
        )).willThrow(new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED));

        mockMvc.perform(post("/v1/games/1/years/1/festival/selections")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION)
                        .header(IdempotencyKey.HEADER, VALID_IDEMPOTENCY_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "eventType": "PINPOINT"
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.statusCode").value(409))
                .andExpect(jsonPath("$.businessCode").value("IDEMPOTENCY_KEY_REUSED"))
                .andExpect(jsonPath("$.message").value("같은 요청 키로 다른 내용을 보냈습니다."));
    }

    @Test
    @DisplayName("예상하지 못한 오류는 원인을 숨기고 500 INTERNAL_SERVER_ERROR를 반환한다")
    void returns500WhenUnexpectedErrorOccurs() throws Exception {
        given(festivalSelectionService.selectEvent(10L, 1L, 1, "SPEED_BINGO"))
                .willThrow(new RuntimeException("internal sensitive error"));

        mockMvc.perform(post("/v1/games/1/years/1/festival/selections")
                        .header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION)
                        .header(IdempotencyKey.HEADER, VALID_IDEMPOTENCY_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "eventType": "SPEED_BINGO"
                                }
                                """))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.statusCode").value(500))
                .andExpect(jsonPath("$.businessCode").value("INTERNAL_SERVER_ERROR"))
                .andExpect(jsonPath("$.message").value("서버 내부 오류가 발생했습니다."));
    }
}
