package com.parentingbystudy.backend.global.security;

import com.parentingbystudy.backend.auth.service.SessionService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.ObjectMapper;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class AuthenticationFilterTest {

    @Test
    void disabledDebugReturnsNotFoundBeforeUserAuthentication() throws Exception {
        SessionService sessions = mock(SessionService.class);
        AuthenticationFilter filter = new AuthenticationFilter(sessions,
                new SecurityErrorWriter(new ObjectMapper()), "service-token", false, Set.of("admin@example.com"));
        MockHttpServletRequest request = new MockHttpServletRequest("PUT", "/v1/debug/games/1/stats");
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getContentAsString()).contains("API_NOT_FOUND");
        assertThat(chain.getRequest()).isNull();
        verifyNoInteractions(sessions);
    }

    @Test
    void missingConfiguredServiceTokenRejectsEveryServiceRequest() throws Exception {
        SessionService sessions = mock(SessionService.class);
        AuthenticationFilter filter = new AuthenticationFilter(sessions,
                new SecurityErrorWriter(new ObjectMapper()), "", true, Set.of());
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/internal/v1/ai-callbacks/document-processing");
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer supplied-token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentAsString()).contains("SERVICE_AUTH_FAILED");
        assertThat(chain.getRequest()).isNull();
        verifyNoInteractions(sessions);
    }
}
