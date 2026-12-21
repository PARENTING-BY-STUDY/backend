package com.parentingbystudy.backend.learning.progress.controller;

import com.parentingbystudy.backend.learning.progress.service.SubtopicEntryService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.GlobalExceptionHandler;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import com.parentingbystudy.backend.learning.progress.dto.response.SubtopicEntryResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SubtopicEntryControllerTest {

    private final SubtopicEntryService service = mock(SubtopicEntryService.class);
    private final SubtopicEntryController controller = new SubtopicEntryController(service);

    @Test
    void omittedBodyMeansOrdinaryEntry() {
        String key = UUID.randomUUID().toString();
        controller.enter(2, 3, key, null, new MemberPrincipal(1L, null));
        verify(service).enter(1, 2, 3, false, key);
    }

    @Test
    void missingAuthenticationIsRejected() {
        var error = assertThrows(BusinessException.class,
                () -> controller.enter(2, 3, UUID.randomUUID().toString(), null, null));
        assertEquals(ErrorCode.AUTHENTICATION_REQUIRED, error.getErrorCode());
        verifyNoInteractions(service);
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    // 실제 로그인이나 DB 연결 없이 공통 필터가 만든 인증 객체부터 MVC 인자 변환까지 확인한다.
    private MockMvc authenticatedMvc(Object principal, String role) {
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                principal, null, List.of(new SimpleGrantedAuthority(role))));
        return MockMvcBuilders.standaloneSetup(controller)
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void authenticatedMemberIdComesFromSecurityContext() throws Exception {
        String key = UUID.randomUUID().toString();
        when(service.enter(42, 2, 3, true, key)).thenReturn(new SubtopicEntryResponse("3", "3", true, true));

        authenticatedMvc(new MemberPrincipal(42, null), "ROLE_USER")
                .perform(post("/v1/games/2/subtopics/3/entries")
                        .header("Idempotency-Key", key)
                        .contentType("application/json").content("{\"resume\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subtopicId").isString())
                .andExpect(jsonPath("$.subtopicId").value("3"))
                .andExpect(jsonPath("$.chapterId").isString())
                .andExpect(jsonPath("$.chapterId").value("3"));
        verify(service).enter(42, 2, 3, true, key);
    }

    @Test
    void alreadyResumedIncludesExplicitNullChapter() throws Exception {
        String key = UUID.randomUUID().toString();
        when(service.enter(42, 2, 3, true, key)).thenReturn(new SubtopicEntryResponse("3", null, false, false));

        authenticatedMvc(new MemberPrincipal(42, null), "ROLE_USER")
                .perform(post("/v1/games/2/subtopics/3/entries")
                        .header("Idempotency-Key", key)
                        .contentType("application/json").content("{\"resume\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chapterId").hasJsonPath())
                .andExpect(jsonPath("$.chapterId").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.newlyAdded").value(false))
                .andExpect(jsonPath("$.resumed").value(false));
    }

    @Test
    void internalServiceCannotActAsMember() throws Exception {
        authenticatedMvc("SERVICE", "ROLE_SERVICE")
                .perform(post("/v1/games/2/subtopics/3/entries")
                        .header("Idempotency-Key", UUID.randomUUID().toString()))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }
}
