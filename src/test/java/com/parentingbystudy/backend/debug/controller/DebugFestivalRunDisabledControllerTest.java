package com.parentingbystudy.backend.debug.controller;

import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.parentingbystudy.backend.auth.service.SessionService;
import com.parentingbystudy.backend.debug.service.DebugFestivalRunService;
import com.parentingbystudy.backend.global.error.GlobalExceptionHandler;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import com.parentingbystudy.backend.global.security.SecurityConfig;
import com.parentingbystudy.backend.global.security.SecurityErrorWriter;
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

@WebMvcTest(controllers = DebugFestivalRunController.class)
@Import({SecurityConfig.class, SecurityErrorWriter.class, GlobalExceptionHandler.class})
@TestPropertySource(properties = {
        "app.debug.enabled=false",
        "app.debug.admin-emails=admin@example.com"
})
class DebugFestivalRunDisabledControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DebugFestivalRunService service;

    @MockitoBean
    private SessionService sessionService;

    @MockitoBean
    private ResourceAccessService resourceAccessService;

    @MockitoBean
    private IdempotencyService idempotencyService;

    @Test
    @DisplayName("디버그가 비활성화된 환경에서는 관리자 요청에도 404 API_NOT_FOUND를 반환한다")
    void returns404WhenDebugDisabled() throws Exception {
        given(sessionService.authenticate("admin-token"))
                .willReturn(new SessionService.AuthenticatedSession(
                        new MemberPrincipal(1L, "admin@example.com"), false));

        mockMvc.perform(post("/v1/debug/games/11/festival-runs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin-token")
                        .header(IdempotencyKey.HEADER, "44444444-4444-4444-8444-444444444444")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"eventKind\":\"PINPOINT\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.statusCode").value(404))
                .andExpect(jsonPath("$.businessCode").value("API_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("요청한 API를 찾을 수 없습니다."));
    }
}
