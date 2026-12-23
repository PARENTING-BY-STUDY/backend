package com.parentingbystudy.backend;

import com.parentingbystudy.backend.auth.service.SessionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 보관 플래시카드 삭제 통합 테스트 (DOC-API-006)
// 한글 데이터가 Windows 기본 인코딩으로 읽혀 깨지지 않도록 UTF-8을 지정한다.
@SpringBootTest(properties = "app.jwt.secret=flashcard-integration-test-secret-32bytes")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql(scripts = "/auth007-data.sql", config = @SqlConfig(encoding = "UTF-8"))
class FlashcardBoxDeletionIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private SessionService sessions;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void deletesSavedCardButKeepsSharedCard() throws Exception {
        deleteCard(1, "11", null).andExpect(status().isNoContent()).andExpect(content().string(""));

        assertThat(count("tbl_saved_flashcard")).isZero();
        // 공통 카드는 다른 회원도 쓰므로 남아 있어야 한다.
        assertThat(count("tbl_flashcard")).isEqualTo(1);
        deleteCard(1, "11", null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode").value("FLASHCARD_NOT_FOUND"));
    }

    @Test
    void retryWithSameKeyReturnsFirstSuccess() throws Exception {
        String key = UUID.randomUUID().toString();
        deleteCard(1, "11", key).andExpect(status().isNoContent());
        deleteCard(1, "11", key).andExpect(status().isNoContent());
    }

    @Test
    void rejectsOtherMembersCard() throws Exception {
        deleteCard(2, "11", null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode").value("FLASHCARD_ACCESS_DENIED"));
        assertThat(count("tbl_saved_flashcard")).isEqualTo(1);
    }

    @Test
    void rejectsNonNumericCardId() throws Exception {
        deleteCard(1, "abc", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"));
    }

    private ResultActions deleteCard(long memberId, String cardId, String key) throws Exception {
        MockHttpServletRequestBuilder request = delete("/v1/flashcard-box/cards/" + cardId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + sessions.issue(memberId));
        if (key != null) {
            request.header("Idempotency-Key", key);
        }
        return mvc.perform(request);
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }
}
