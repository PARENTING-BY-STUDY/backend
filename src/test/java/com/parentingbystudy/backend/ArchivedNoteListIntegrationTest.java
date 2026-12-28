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

// 보관된 정리 노트 목록 조회 통합 테스트 (DOC-API-007)
// 준비 데이터(auth007-data.sql): 회원 1의 과목 11 "자료 1"이 보관 노트 11번(엔딩 후 완료)으로 저장되어 있다.
// 한글 데이터가 Windows 기본 인코딩으로 읽혀 깨지지 않도록 UTF-8을 지정한다.
@SpringBootTest(properties = "app.jwt.secret=archived-note-integration-test-secret")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql(scripts = "/auth007-data.sql", config = @SqlConfig(encoding = "UTF-8"))
class ArchivedNoteListIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private SessionService sessions;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void returnsOwnNotesFromBothReasonsInLatestOrder() throws Exception {
        // 삭제한 과목 13번을 노트 11번보다 나중에 보관하고, 장 두 개를 함께 보관한 상태로 만든다.
        jdbc.update("UPDATE tbl_archived_note SET archived_at = '2026-12-20T00:00:00Z' WHERE archived_note_id = 11");
        jdbc.update("INSERT INTO tbl_archived_note(archived_note_id, material_id, archive_reason, archived_at) "
                + "VALUES (13, 13, 'SUBJECT_DELETED', '2026-12-21T00:00:00Z')");
        jdbc.update("INSERT INTO tbl_subtopic(subtopic_id, source_id, subtopic_title, sort_no) "
                + "VALUES (131, 13, '세포', 1), (132, 13, '광합성', 2)");
        jdbc.update("INSERT INTO tbl_archived_note_chapter(archived_note_id, subtopic_id) VALUES (13, 131), (13, 132)");

        getNotes(1)
                .andExpect(status().isOk())
                // 보관하지 않은 과목 12번은 나오지 않아 두 권뿐이다.
                .andExpect(jsonPath("$.notes.length()").value(2))
                // 최근에 보관한 노트가 먼저 나온다. 삭제한 과목의 노트도 볼 수 있다.
                .andExpect(jsonPath("$.notes[0].archivedNoteId").value("13"))
                .andExpect(jsonPath("$.notes[0].subject").value("삭제 자료"))
                .andExpect(jsonPath("$.notes[0].chapterCount").value(2))
                .andExpect(jsonPath("$.notes[0].archivedFrom").value("SUBJECT_DELETED"))
                // 보관된 장이 없는 노트도 목록에서 빠지지 않고 0장으로 나온다.
                .andExpect(jsonPath("$.notes[1].archivedNoteId").value("11"))
                .andExpect(jsonPath("$.notes[1].subject").value("자료 1"))
                .andExpect(jsonPath("$.notes[1].chapterCount").value(0))
                .andExpect(jsonPath("$.notes[1].archivedFrom").value("ENDING_COMPLETED"));
    }

    @Test
    void returnsEmptyListWithoutOtherMembersNotes() throws Exception {
        // 회원 2는 보관한 노트가 없다. 회원 1의 노트가 보이지 않고 빈 목록이 나와야 한다.
        getNotes(2)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.notes").isArray())
                .andExpect(jsonPath("$.notes").isEmpty());
    }

    @Test
    void requiresLogin() throws Exception {
        mvc.perform(get("/v1/archived-notes"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("AUTHENTICATION_REQUIRED"));
    }

    @Test
    void rejectsExpiredLogin() throws Exception {
        // 로그인한 뒤 세션이 만료된 상황을 만든다.
        String token = sessions.issue(1L);
        jdbc.update("UPDATE tbl_session SET last_activity_at = last_activity_at - interval '40 days', "
                + "issued_at = issued_at - interval '40 days'");

        mvc.perform(get("/v1/archived-notes").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("AUTH_TOKEN_EXPIRED"));
    }

    // 해당 회원으로 로그인해 보관 노트 목록을 요청한다.
    private ResultActions getNotes(long memberId) throws Exception {
        return mvc.perform(get("/v1/archived-notes")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + sessions.issue(memberId)));
    }
}
