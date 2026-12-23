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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 보관 플래시카드 조회 통합 테스트 (DOC-API-005)
// 한글 데이터가 Windows 기본 인코딩으로 읽혀 깨지지 않도록 UTF-8을 지정한다.
@SpringBootTest(properties = "app.jwt.secret=flashcard-integration-test-secret-32bytes")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql(scripts = "/auth007-data.sql", config = @SqlConfig(encoding = "UTF-8"))
class FlashcardBoxIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private SessionService sessions;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void returnsCardsInFirstSavedOrderIncludingRemovedSubject() throws Exception {
        // 삭제한 과목(13번)의 카드를 기존 카드보다 먼저 보관한 상태로 만든다.
        jdbc.update("INSERT INTO tbl_source_locator(locator_id, source_id, page_no) VALUES (13, 13, 3)");
        jdbc.update("INSERT INTO tbl_subtopic(subtopic_id, source_id, subtopic_title, sort_no) VALUES (13, 13, '세포', 1)");
        jdbc.update("INSERT INTO tbl_flashcard(card_id, subtopic_id, term, meaning, locator_id) "
                + "VALUES (13, 13, '엽록체', '광합성이 일어나는 곳', 13)");
        jdbc.update("INSERT INTO tbl_saved_flashcard(saved_card_id, member_id, card_id, subject_label_at_save, saved_at) "
                + "VALUES (99, 1, 13, '생물 1', '2026-01-01T00:00:00Z')");

        getBox(1)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(2))
                .andExpect(jsonPath("$.max").value(50))
                .andExpect(jsonPath("$.cards[0].cardId").value("99"))
                .andExpect(jsonPath("$.cards[0].subject").value("생물 1"))
                .andExpect(jsonPath("$.cards[0].term").value("엽록체"))
                .andExpect(jsonPath("$.cards[0].meaning").value("광합성이 일어나는 곳"))
                .andExpect(jsonPath("$.cards[0].source.documentId").value("13"))
                .andExpect(jsonPath("$.cards[0].source.locator").value("p.3"))
                .andExpect(jsonPath("$.cards[1].cardId").value("11"))
                .andExpect(jsonPath("$.cards[1].source.locator").value("1줄"));
    }

    @Test
    void returnsEmptyBoxWithoutOtherMembersCards() throws Exception {
        getBox(2)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cards").isEmpty())
                .andExpect(jsonPath("$.count").value(0));
    }

    @Test
    void requiresLogin() throws Exception {
        mvc.perform(get("/v1/flashcard-box"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("AUTHENTICATION_REQUIRED"));
    }

    private ResultActions getBox(long memberId) throws Exception {
        return mvc.perform(get("/v1/flashcard-box")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + sessions.issue(memberId)));
    }
}
