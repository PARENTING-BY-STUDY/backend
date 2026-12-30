package com.parentingbystudy.backend.learning.content.controller;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.GlobalExceptionHandler;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import com.parentingbystudy.backend.learning.content.dto.response.LearningNoteResponse;
import com.parentingbystudy.backend.learning.content.dto.response.LearningNoteResponse.Block;
import com.parentingbystudy.backend.learning.content.dto.response.LearningNoteResponse.Chapter;
import com.parentingbystudy.backend.learning.content.dto.response.LearningNoteResponse.Source;
import com.parentingbystudy.backend.learning.content.service.LearningNoteService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class LearningNoteControllerTest {

    private static final String URL = "/v1/games/20/subjects/30/note";
    private final LearningNoteService service = mock(LearningNoteService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new LearningNoteController(service))
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .setControllerAdvice(new GlobalExceptionHandler()).build();

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private void login() {
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new MemberPrincipal(10, "test@example.com"), null, List.of()));
    }

    @Test
    void anonymousRequestIsRejectedBeforeReading() throws Exception {
        mvc.perform(get(URL)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("AUTHENTICATION_REQUIRED"));
        verifyNoInteractions(service);
    }

    @Test
    void servicePrincipalCannotReadMemberNotes() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                "SERVICE", null, List.of()));
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    void returnsStringIdsAndNestedSources() throws Exception {
        login();
        var block = new Block("QA", "내용", List.of(new Source("30", "p.3", "근거 문장")));
        var chapter = new Chapter("40", 1, "식물", List.of(block));
        when(service.read(10, 20, 30)).thenReturn(new LearningNoteResponse("30", "40", List.of(chapter), List.of()));
        mvc.perform(get(URL)).andExpect(status().isOk())
                .andExpect(jsonPath("$.documentId").isString())
                .andExpect(jsonPath("$.currentChapterId").value("40"))
                .andExpect(jsonPath("$.chapters[0].chapterId").isString())
                .andExpect(jsonPath("$.chapters[0].no").value(1))
                .andExpect(jsonPath("$.chapters[0].title").value("식물"))
                .andExpect(jsonPath("$.chapters[0].blocks[0].sources[0].locator").value("p.3"))
                .andExpect(jsonPath("$.chapters[0].blocks[0].sources[0].evidenceExcerpt").value("근거 문장"))
                .andExpect(jsonPath("$.links").isEmpty());
    }

    @Test
    void notReadyUsesCommonErrorResponse() throws Exception {
        login();
        when(service.read(10, 20, 30)).thenThrow(new BusinessException(ErrorCode.DOCUMENT_PROCESSING));
        mvc.perform(get(URL)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("DOCUMENT_PROCESSING"));
    }
}
