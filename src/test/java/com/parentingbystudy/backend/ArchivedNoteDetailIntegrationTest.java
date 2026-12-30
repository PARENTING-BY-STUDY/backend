package com.parentingbystudy.backend;

import com.parentingbystudy.backend.auth.service.SessionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 보관된 정리 노트 열람 통합 테스트 (DOC-API-008)
// 준비 데이터(auth007-data.sql): 회원 1의 과목 11 "자료 1"이 보관 노트 11번(엔딩 후 완료)으로 저장되어 있다.
// 한글 데이터가 Windows 기본 인코딩으로 읽혀 깨지지 않도록 UTF-8을 지정한다.
@SpringBootTest(properties = "app.jwt.secret=archived-note-integration-test-secret")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql(scripts = "/auth007-data.sql", config = @SqlConfig(encoding = "UTF-8"))
class ArchivedNoteDetailIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private SessionService sessions;

    @Autowired
    private JdbcTemplate jdbc;

    // 삭제한 과목 13번을 보관 노트 13번으로 만든다.
    // 1장에는 칸 2개, 2장에는 칸 1개가 있고, 3장은 보관하지 않은 장이다.
    @BeforeEach
    void archiveRemovedSubject() {
        jdbc.update("INSERT INTO tbl_archived_note(archived_note_id, material_id, archive_reason) "
                + "VALUES (13, 13, 'SUBJECT_DELETED')");
        jdbc.update("INSERT INTO tbl_subtopic(subtopic_id, source_id, subtopic_title, sort_no, note_prepared_at) VALUES "
                + "(131, 13, '세포', 1, now()), (132, 13, '광합성', 2, now()), (133, 13, '호흡', 3, now())");
        // 순서가 지켜지는지 보려고 2장을 1장보다 먼저 보관한다.
        jdbc.update("INSERT INTO tbl_archived_note_chapter(archived_note_id, subtopic_id) VALUES (13, 132), (13, 131)");
        jdbc.update("INSERT INTO tbl_note_block(block_id, subtopic_id, block_no, block_type, render_payload) VALUES "
                + "(1, 131, 1, 'QA', '{\"content\":\"세포란?\"}'), (2, 131, 2, 'SUMMARY', '{\"content\":\"세포 요약\"}'), "
                + "(3, 132, 1, 'QA', '{\"content\":\"광합성이란?\"}'), (4, 133, 1, 'QA', '{\"content\":\"호흡이란?\"}')");
        jdbc.update("INSERT INTO tbl_source_locator(locator_id, source_id, page_no) VALUES (131, 13, 3), (132, 13, 5)");
        jdbc.update("INSERT INTO tbl_note_block_evidence(block_id, locator_id, evidence_excerpt) VALUES "
                + "(1, 131, '근거 1'), (1, 132, '근거 2'), (2, 131, '근거 3'), (3, 132, '근거 4'), (4, 132, '근거 5')");
    }

    @Test
    void returnsArchivedChaptersEvenAfterSubjectIsRemoved() throws Exception {
        getNote(1, "13")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.archivedNoteId").value("13"))
                .andExpect(jsonPath("$.subject").value("삭제 자료"))
                // 보관한 두 장만 장 순서대로 나온다. 보관하지 않은 3장은 나오지 않는다.
                .andExpect(jsonPath("$.chapters.length()").value(2))
                .andExpect(jsonPath("$.chapters[0].chapterId").value("131"))
                .andExpect(jsonPath("$.chapters[0].no").value(1))
                // 장마다 자기 제목이 나온다.
                .andExpect(jsonPath("$.chapters[0].title").value("세포"))
                .andExpect(jsonPath("$.chapters[0].blocks.length()").value(2))
                .andExpect(jsonPath("$.chapters[0].blocks[0].type").value("QA"))
                .andExpect(jsonPath("$.chapters[0].blocks[0].content").value("세포란?"))
                // 근거가 두 개인 칸은 칸이 두 번 나오지 않고, 한 칸 안에 원문 위치 두 개가 들어간다.
                .andExpect(jsonPath("$.chapters[0].blocks[0].sources.length()").value(2))
                .andExpect(jsonPath("$.chapters[0].blocks[0].sources[0].documentId").value("13"))
                .andExpect(jsonPath("$.chapters[0].blocks[0].sources[0].locator").value("p.3"))
                .andExpect(jsonPath("$.chapters[0].blocks[0].sources[1].locator").value("p.5"))
                .andExpect(jsonPath("$.chapters[0].blocks[1].type").value("SUMMARY"))
                .andExpect(jsonPath("$.chapters[1].chapterId").value("132"))
                .andExpect(jsonPath("$.chapters[1].title").value("광합성"));
    }

    @Test
    void returnsEvidenceSentenceWithItsLocation() throws Exception {
        getNote(1, "13")
                .andExpect(status().isOk())
                // 근거가 두 개인 칸은 원문 위치와 근거 문장이 짝이 맞게 나온다. (기획서 8-1)
                .andExpect(jsonPath("$.chapters[0].blocks[0].sources[0].locator").value("p.3"))
                .andExpect(jsonPath("$.chapters[0].blocks[0].sources[0].evidenceExcerpt").value("근거 1"))
                .andExpect(jsonPath("$.chapters[0].blocks[0].sources[1].locator").value("p.5"))
                .andExpect(jsonPath("$.chapters[0].blocks[0].sources[1].evidenceExcerpt").value("근거 2"))
                // 같은 위치(p.3)를 쓰는 다른 칸에는 그 칸의 근거 문장이 나온다.
                .andExpect(jsonPath("$.chapters[0].blocks[1].sources[0].locator").value("p.3"))
                .andExpect(jsonPath("$.chapters[0].blocks[1].sources[0].evidenceExcerpt").value("근거 3"))
                .andExpect(jsonPath("$.chapters[1].blocks[0].sources[0].evidenceExcerpt").value("근거 4"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  \t\n"})
    void excludesBlankEvidence(String blank) throws Exception {
        // 두 근거 중 하나가 빈 글이면 그 근거만 빠지고, 내용이 있는 근거는 남는다.
        jdbc.update("UPDATE tbl_note_block_evidence SET evidence_excerpt = ? WHERE block_id = 1 AND locator_id = 131", blank);
        getNote(1, "13")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chapters[0].blocks[0].sources.length()").value(1))
                .andExpect(jsonPath("$.chapters[0].blocks[0].sources[0].locator").value("p.5"))
                .andExpect(jsonPath("$.chapters[0].blocks[0].sources[0].evidenceExcerpt").value("근거 2"));
    }

    @Test
    void neverExposesOtherMembersEvidenceOrWholeSource() throws Exception {
        // 회원 2의 자료(22번)로 만든 노트와 근거
        jdbc.update("INSERT INTO tbl_subtopic(subtopic_id, source_id, subtopic_title, sort_no, note_prepared_at) "
                + "VALUES (221, 22, '다른 회원의 장', 1, now())");
        jdbc.update("INSERT INTO tbl_note_block(block_id, subtopic_id, block_no, block_type, render_payload) "
                + "VALUES (5, 221, 1, 'QA', '{\"content\":\"다른 회원의 칸\"}')");
        jdbc.update("INSERT INTO tbl_source_locator(locator_id, source_id, page_no) VALUES (221, 22, 1)");
        // 내 칸에 다른 자료의 위치를 잘못 연결하는 일은 DB 규칙(ensure_learning_relations)이 저장할 때 막는다.
        jdbc.update("INSERT INTO tbl_note_block_evidence(block_id, locator_id, evidence_excerpt) "
                + "VALUES (5, 221, '다른 회원의 근거')");
        // 검색용으로 저장된 원문 조각. 근거 문장보다 긴 원문 전체가 들어 있다.
        jdbc.update("INSERT INTO tbl_source_chunk(locator_id, chunk_text) VALUES (131, '근거 1 앞뒤로 이어지는 원본 전체 글')");

        getNote(1, "13")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chapters[0].blocks[0].sources.length()").value(2))
                .andExpect(content().string(not(containsString("다른 회원"))))
                .andExpect(content().string(not(containsString("원본 전체 글"))));
    }

    @Test
    void rejectsOtherMembersNote() throws Exception {
        getNote(2, "13")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode").value("ARCHIVED_NOTE_ACCESS_DENIED"));
    }

    @Test
    void returnsNotFoundForMissingOrDeletedNote() throws Exception {
        // 처음부터 없는 번호
        getNote(1, "999")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode").value("ARCHIVED_NOTE_NOT_FOUND"));

        // 있었지만 삭제한 노트
        jdbc.update("DELETE FROM tbl_archived_note WHERE archived_note_id = 13");
        getNote(1, "13")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode").value("ARCHIVED_NOTE_NOT_FOUND"));
    }

    @Test
    void failsInsteadOfHidingBrokenBlocks() throws Exception {
        // 근거가 사라진 칸이 있으면 그 칸만 몰래 빼지 않고 서버 오류로 알린다.
        jdbc.update("DELETE FROM tbl_note_block_evidence WHERE block_id = 2");
        getNote(1, "13").andExpect(status().isInternalServerError());

        // 칸이 하나도 없는 장이 있어도 빈 장을 정상처럼 보여 주지 않는다.
        jdbc.update("DELETE FROM tbl_note_block WHERE subtopic_id = 131");
        getNote(1, "13").andExpect(status().isInternalServerError());
    }

    @Test
    void requiresLoginAndNumericId() throws Exception {
        mvc.perform(get("/v1/archived-notes/13"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("AUTHENTICATION_REQUIRED"));
        // 번호가 숫자가 아니면 공통 입력 오류로 처리한다.
        getNote(1, "abc")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"));
    }

    // 해당 회원으로 로그인해 보관 노트 한 권을 요청한다.
    private ResultActions getNote(long memberId, String archivedNoteId) throws Exception {
        return mvc.perform(get("/v1/archived-notes/" + archivedNoteId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + sessions.issue(memberId)));
    }
}
