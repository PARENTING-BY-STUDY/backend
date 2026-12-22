package com.parentingbystudy.backend.learning.content.service;

import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.GlobalExceptionHandler;
import com.parentingbystudy.backend.global.idempotency.IdempotencyRepository;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import com.parentingbystudy.backend.learning.content.controller.LearningNoteController;
import com.parentingbystudy.backend.learning.content.dto.response.LearningNoteResponse.Source;
import com.parentingbystudy.backend.learning.content.repository.LearningNoteRepository;
import com.parentingbystudy.backend.learning.progress.repository.SubtopicEntryRepository;
import com.parentingbystudy.backend.learning.progress.service.EntryIdempotency;
import com.parentingbystudy.backend.learning.progress.service.SubtopicEntryService;
import com.parentingbystudy.backend.schedule.repository.MonthPlanRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(classes = LearningNoteIntegrationTest.Config.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = "spring.config.name=learning-integration-test")
@Transactional
class LearningNoteIntegrationTest {

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @Import({LearningNoteService.class, LearningNoteRepository.class, SubtopicEntryRepository.class,
            SubtopicEntryService.class, EntryIdempotency.class, IdempotencyService.class, IdempotencyRepository.class})
    static class Config {
        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer(DockerImageName.parse("pgvector/pgvector:pg17")
                    .asCompatibleSubstituteFor("postgres"));
        }

        @Bean
        Clock clock() {
            return Clock.systemUTC();
        }
    }

    // 노트 조회는 일반 진입만 사용하므로 학습 재개에 필요한 의존성은 모의 객체로 대신한다.
    @MockitoBean
    private DaughterService daughterService;
    @MockitoBean
    private MonthPlanRepository monthPlans;

    private final JdbcTemplate db;
    private final LearningNoteService notes;
    private final SubtopicEntryService entry;

    @Autowired
    LearningNoteIntegrationTest(JdbcTemplate db, LearningNoteService notes, SubtopicEntryService entry) {
        this.db = db;
        this.notes = notes;
        this.entry = entry;
    }

    @BeforeEach
    void prepareSharedSource() {
        db.execute("""
                INSERT INTO tbl_member (member_id,nickname,terms_agreed_at,privacy_agreed_at,free_hint_next_reset_at)
                VALUES (101,'첫회원',now(),now(),now()), (102,'둘회원',now(),now(),now());
                INSERT INTO tbl_daughter (daughter_id,member_id,daughter_name,birth_month,birth_day,lifecycle_state)
                VALUES (201,101,'하나',1,1,'RAISING'), (202,102,'두리',1,1,'RAISING');
                INSERT INTO tbl_source (source_id,content_hash,file_format,size_bytes)
                VALUES (301,repeat('a',64),'TXT',100);
                INSERT INTO tbl_member_material (material_id,member_id,source_id,material_name)
                VALUES (401,101,301,'과학'), (402,102,301,'과학');
                INSERT INTO tbl_subtopic (subtopic_id,source_id,subtopic_title,sort_no,note_prepared_at)
                VALUES (503,301,'빛',1,now()), (501,301,'식물',2,now()), (502,301,'호흡',3,now());
                INSERT INTO tbl_subject_progress (progress_id,material_id,current_subtopic_id)
                VALUES (601,401,NULL), (602,402,502);
                INSERT INTO tbl_chapter_unlock (progress_id,subtopic_id) VALUES (602,502);
                INSERT INTO tbl_note_block (block_id,subtopic_id,block_no,block_type,render_payload)
                VALUES (701,503,2,'SUMMARY','{"content":"둘째 칸"}'), (702,503,1,'QA','{"content":"첫째 칸"}'),
                       (703,501,1,'TIMELINE','{"content":"둘째 장"}'), (704,502,1,'QA','{"content":"타인 공개"}');
                INSERT INTO tbl_source_locator (locator_id,source_id,page_no) VALUES (801,301,5),(802,301,3);
                INSERT INTO tbl_source_locator (locator_id,source_id,heading,line_start,line_end)
                VALUES (803,301,'식물',7,9);
                INSERT INTO tbl_note_block_evidence (block_id,locator_id,evidence_excerpt)
                VALUES (701,801,'요약 근거'),(702,801,'가'),(702,802,'나'),(703,803,'다'),(704,802,'호흡 근거');
                """);
    }

    @Test
    void entryUnlocksOnlyOwnChapterAndReadsDoNotAdvanceProgress() {
        assertError(ErrorCode.DOCUMENT_PROCESSING, 201, 401);
        entry.enter(101, 201, 503, false, UUID.randomUUID().toString());
        var note = notes.read(101, 201, 401);
        assertEquals("401", note.documentId());
        assertEquals("503", note.currentChapterId());
        assertEquals(1, note.chapters().size());
        var blocks = note.chapters().getFirst().blocks();
        assertEquals(2, blocks.size());
        assertEquals("첫째 칸", blocks.getFirst().content());
        assertEquals(List.of(new Source("401", "p.3"), new Source("401", "p.5")), blocks.getFirst().sources());
        assertEquals(List.of(new Source("401", "p.5")), blocks.getLast().sources());
        assertEquals(note, notes.read(101, 201, 401));
        assertEquals(1, db.queryForObject("SELECT count(*) FROM tbl_chapter_unlock WHERE progress_id=601", Integer.class));
        assertEquals("502", notes.read(102, 202, 402).currentChapterId());
    }

    @Test
    void missingEvidenceInOneBlockPreventsPartialDisclosure() {
        entry.enter(101, 201, 503, false, UUID.randomUUID().toString());
        db.update("DELETE FROM tbl_note_block_evidence WHERE block_id=701");
        assertError(ErrorCode.DOCUMENT_PROCESSING, 201, 401);
    }

    @Test
    void previousChapterRequiresNonBlankEvidence() {
        db.update("UPDATE tbl_subject_progress SET current_subtopic_id=501 WHERE progress_id=601");
        db.update("INSERT INTO tbl_chapter_unlock(progress_id,subtopic_id) VALUES (601,501),(601,503)");
        db.update("UPDATE tbl_note_block_evidence SET evidence_excerpt=? WHERE block_id=701", "  \t\n");
        assertError(ErrorCode.DOCUMENT_PROCESSING, 201, 401);
    }

    @Test
    void onlyValidSourcesRemainWhenOneExcerptIsBlank() {
        entry.enter(101, 201, 503, false, UUID.randomUUID().toString());
        db.update("UPDATE tbl_note_block_evidence SET evidence_excerpt='' WHERE block_id=702 AND locator_id=801");
        var block = notes.read(101, 201, 401).chapters().getFirst().blocks().getFirst();
        assertEquals(List.of(new Source("401", "p.3")), block.sources());
    }

    @Test
    void returnsUnlockedChaptersInBookOrderAndOpensCurrent() {
        db.update("UPDATE tbl_subject_progress SET current_subtopic_id=501 WHERE progress_id=601");
        db.update("INSERT INTO tbl_chapter_unlock(progress_id,subtopic_id) VALUES (601,501),(601,503)");
        var note = notes.read(101, 201, 401);
        assertEquals("501", note.currentChapterId());
        assertEquals(List.of("503", "501"), note.chapters().stream().map(c -> c.chapterId()).toList());
        assertEquals("식물 · 7~9줄", note.chapters().getLast().blocks().getFirst().sources().getFirst().locator());
        assertTrue(note.links().isEmpty());
    }

    @Test
    void currentChapterMustBeUnlockedAndPrepared() {
        db.update("UPDATE tbl_subject_progress SET current_subtopic_id=501 WHERE progress_id=601");
        assertError(ErrorCode.DOCUMENT_PROCESSING, 201, 401);
        db.update("INSERT INTO tbl_chapter_unlock(progress_id,subtopic_id) VALUES (601,501)");
        db.update("UPDATE tbl_subtopic SET note_prepared_at=NULL WHERE subtopic_id=501");
        assertError(ErrorCode.DOCUMENT_PROCESSING, 201, 401);
    }

    @Test
    void unpreparedPreviousChapterCannotDisappearFromNote() {
        db.update("UPDATE tbl_subject_progress SET current_subtopic_id=501 WHERE progress_id=601");
        db.update("INSERT INTO tbl_chapter_unlock(progress_id,subtopic_id) VALUES (601,501),(601,503)");
        db.update("UPDATE tbl_subtopic SET note_prepared_at=NULL WHERE subtopic_id=503");
        assertError(ErrorCode.DOCUMENT_PROCESSING, 201, 401);
    }

    @Test
    void emptyChapterBlocksReadingOnlyAfterUnlock() {
        db.update("UPDATE tbl_subject_progress SET current_subtopic_id=501 WHERE progress_id=601");
        db.update("INSERT INTO tbl_chapter_unlock(progress_id,subtopic_id) VALUES (601,501)");
        db.update("DELETE FROM tbl_note_block WHERE subtopic_id=503");

        // 미공개 장은 비어 있어도 현재 회원의 노트 열람에 영향을 주지 않는다.
        assertEquals("501", notes.read(101, 201, 401).currentChapterId());
        db.update("INSERT INTO tbl_chapter_unlock(progress_id,subtopic_id) VALUES (601,503)");
        assertError(ErrorCode.DOCUMENT_PROCESSING, 201, 401);
        db.update("UPDATE tbl_subject_progress SET current_subtopic_id=503 WHERE progress_id=601");
        assertError(ErrorCode.DOCUMENT_PROCESSING, 201, 401);
    }

    @Test
    void readsAllNineBlockTypesWithoutReturningPrivatePayloadFields() {
        var types = List.of("QA", "CONCEPT_MAP", "COMPARISON_TABLE", "TIMELINE", "FORMULA_EXAMPLE",
                "EXCERPT_EXPLANATION", "CODE_OUTPUT", "COMMON_CONFUSION", "SUMMARY");
        for (int i = 0; i < types.size(); i++) {
            db.update("""
                    INSERT INTO tbl_note_block (subtopic_id,block_no,block_type,render_payload)
                    VALUES (502,?,?,jsonb_build_object('content',cast(? as text),'extra','내부값'))
                    """, i + 2, types.get(i), "내용" + i);
        }
        db.update("""
                INSERT INTO tbl_note_block_evidence(block_id,locator_id,evidence_excerpt)
                SELECT block_id,802,'근거' FROM tbl_note_block WHERE subtopic_id=502 AND block_no > 1
                """);
        var blocks = notes.read(102, 202, 402).chapters().getFirst().blocks();
        assertEquals(10, blocks.size());
        for (int i = 0; i < types.size(); i++) {
            assertEquals(types.get(i), blocks.get(i + 1).type());
            assertEquals("내용" + i, blocks.get(i + 1).content());
        }
    }

    @Test
    void noProgressIsDifferentFromMissingSubject() {
        db.update("DELETE FROM tbl_subject_progress WHERE progress_id=601");
        assertError(ErrorCode.DOCUMENT_PROCESSING, 201, 401);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"content\":\"  \"}", "{\"content\":{\"extra\":true}}"})
    void malformedPreparedBlockDoesNotReturnAValidNote(String payload) {
        db.update("UPDATE tbl_note_block SET render_payload=cast(? as jsonb) WHERE block_id=704", payload);
        var error = assertThrows(BusinessException.class, () -> notes.read(102, 202, 402));
        assertEquals(ErrorCode.INTERNAL_SERVER_ERROR, error.getErrorCode());
    }

    @Test
    void lockedSubjectCannotExposeNotes() {
        db.update("UPDATE tbl_member_material SET quota_locked=true WHERE material_id=401");
        var error = assertThrows(BusinessException.class, () -> notes.read(101, 201, 401));
        assertEquals(ErrorCode.SUBSCRIPTION_REQUIRED, error.getErrorCode());
        assertEquals("구독해야 자료를 볼 수 있습니다.", error.getMessage());
    }

    @Test
    void lockedSubjectOfOtherMemberStaysAccessDenied() {
        db.update("UPDATE tbl_member_material SET quota_locked=true WHERE material_id=402");
        assertError(ErrorCode.DOCUMENT_ACCESS_DENIED, 201, 402);
    }

    // 같은 잠긴 과목을 소유자와 다른 회원이 요청했을 때 실제 서비스 예외가 HTTP 응답까지 유지되어야 한다.
    @ParameterizedTest
    @CsvSource({
            "102,202,SUBSCRIPTION_REQUIRED,구독해야 자료를 볼 수 있습니다.",
            "101,201,DOCUMENT_ACCESS_DENIED,다른 회원의 자료에 접근할 수 없습니다."
    })
    void lockedNoteResponseUsesOwnerSpecificMessage(long member, long game, String code, String message) throws Exception {
        db.update("UPDATE tbl_member_material SET quota_locked=true WHERE material_id=402");
        var mvc = MockMvcBuilders.standaloneSetup(new LearningNoteController(notes))
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        var previous = SecurityContextHolder.getContext();
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new MemberPrincipal(member, "test@example.com"), null, List.of()));
        try {
            SecurityContextHolder.setContext(context);
            mvc.perform(get("/v1/games/{gameId}/subjects/402/note", game))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.statusCode").value(403))
                    .andExpect(jsonPath("$.businessCode").value(code))
                    .andExpect(jsonPath("$.message").value(message))
                    .andExpect(jsonPath("$.chapters").doesNotExist())
                    .andExpect(jsonPath("$.links").doesNotExist());
        } finally {
            SecurityContextHolder.setContext(previous);
        }
        assertEquals("구독 회원만 이용할 수 있습니다.", new BusinessException(ErrorCode.SUBSCRIPTION_REQUIRED).getMessage());
    }

    @Test
    void checksGameAndMaterialSeparately() {
        assertError(ErrorCode.GAME_ACCESS_DENIED, 202, 401);
        assertError(ErrorCode.DOCUMENT_ACCESS_DENIED, 201, 402);
        assertError(ErrorCode.DOCUMENT_NOT_FOUND, 201, 999);
        db.update("UPDATE tbl_member_material SET removed_at=now() WHERE material_id=401");
        assertError(ErrorCode.DOCUMENT_NOT_FOUND, 201, 401);
    }

    private void assertError(ErrorCode code, long game, long material) {
        var error = assertThrows(BusinessException.class, () -> notes.read(101, game, material));
        assertEquals(code, error.getErrorCode());
    }
}
