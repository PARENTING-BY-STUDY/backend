package com.parentingbystudy.backend.learning.content.service;

import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.GlobalExceptionHandler;
import com.parentingbystudy.backend.global.idempotency.IdempotencyRepository;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import com.parentingbystudy.backend.integration.ai.client.ConceptGraphClient;
import com.parentingbystudy.backend.integration.ai.dto.ConceptGraphResponse;
import com.parentingbystudy.backend.integration.ai.dto.ConceptGraphResponse.Concept;
import com.parentingbystudy.backend.integration.ai.dto.ConceptGraphResponse.Confusion;
import com.parentingbystudy.backend.integration.ai.dto.ConceptGraphResponse.Hierarchy;
import com.parentingbystudy.backend.integration.ai.dto.ConceptGraphResponse.Prerequisite;
import com.parentingbystudy.backend.learning.content.controller.LearningNoteController;
import com.parentingbystudy.backend.learning.content.dto.response.LearningNoteResponse.Link;
import com.parentingbystudy.backend.learning.content.dto.response.LearningNoteResponse.Source;
import com.parentingbystudy.backend.learning.content.repository.LearningNoteRepository;
import com.parentingbystudy.backend.learning.content.repository.LearningNoteRepository.ConceptRow;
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
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(classes = LearningNoteIntegrationTest.Config.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = "spring.config.name=learning-integration-test")
// 노트 열람은 항상 새 트랜잭션에서 읽으므로 테스트를 @Transactional로 묶으면 준비한 데이터가 보이지 않는다.
// 그래서 데이터를 실제로 저장하고, 매 테스트를 시작할 때 이 테스트 전용 DB(Testcontainers)를 비운다.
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
    // 실제 AI 서버를 부르지 않도록 가짜로 바꾼다. 테스트마다 돌려줄 관계를 정한다. (AI-API-009)
    @MockitoBean
    private ConceptGraphClient conceptGraphClient;

    private final JdbcTemplate db;
    private final LearningNoteService notes;
    private final LearningNoteRepository repository;
    private final SubtopicEntryService entry;
    private final TransactionTemplate transaction;

    @Autowired
    LearningNoteIntegrationTest(JdbcTemplate db, LearningNoteService notes, LearningNoteRepository repository,
                                SubtopicEntryService entry, TransactionTemplate transaction) {
        this.db = db;
        this.notes = notes;
        this.repository = repository;
        this.entry = entry;
        this.transaction = transaction;
    }

    @BeforeEach
    void prepareSharedSource() {
        db.execute("TRUNCATE TABLE tbl_member, tbl_source RESTART IDENTITY CASCADE");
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
        // 근거가 두 개인 칸도 위치마다 자기 근거 문장이 짝지어져야 한다. (3쪽은 '나', 5쪽은 '가')
        assertEquals(List.of(new Source("401", "p.3", "나"), new Source("401", "p.5", "가")), blocks.getFirst().sources());
        assertEquals(List.of(new Source("401", "p.5", "요약 근거")), blocks.getLast().sources());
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
        assertEquals(List.of(new Source("401", "p.3", "나")), block.sources());
    }

    @Test
    void returnsUnlockedChaptersInBookOrderAndOpensCurrent() {
        db.update("UPDATE tbl_subject_progress SET current_subtopic_id=501 WHERE progress_id=601");
        db.update("INSERT INTO tbl_chapter_unlock(progress_id,subtopic_id) VALUES (601,501),(601,503)");
        var note = notes.read(101, 201, 401);
        assertEquals("501", note.currentChapterId());
        assertEquals(List.of("503", "501"), note.chapters().stream().map(c -> c.chapterId()).toList());
        // 장마다 자기 제목이 나와야 한다. 503은 빛, 501은 식물이다.
        assertEquals(List.of("빛", "식물"), note.chapters().stream().map(c -> c.title()).toList());
        assertEquals("식물 · 7~9줄", note.chapters().getLast().blocks().getFirst().sources().getFirst().locator());
        assertTrue(note.links().isEmpty());
    }

    @Test
    void findsConceptsOnlyFromCurrentAndUnlockedEarlierChapters() {
        // 장 순서는 503(1번), 501(2번), 502(3번)이고, 첫 회원은 지금 501을 배우고 있다.
        db.update("""
                INSERT INTO tbl_subtopic_concept (subtopic_id, concept_key)
                VALUES (503,'빛'), (501,'광합성'), (501,'엽록체'), (502,'세포 호흡')
                """);
        db.update("UPDATE tbl_subject_progress SET current_subtopic_id=501 WHERE progress_id=601");
        db.update("INSERT INTO tbl_chapter_unlock(progress_id,subtopic_id) VALUES (601,501)");
        // 503은 앞 장이지만 아직 공개되지 않았으므로 나오지 않는다.
        assertEquals(List.of(new ConceptRow(301L, 501L, "광합성"), new ConceptRow(301L, 501L, "엽록체")),
                repository.findUnlockedConcepts(101, 401));

        // 503과 502를 공개해도 현재 장보다 뒤에 있는 502는 나오지 않는다.
        db.update("INSERT INTO tbl_chapter_unlock(progress_id,subtopic_id) VALUES (601,503),(601,502)");
        assertEquals(List.of(new ConceptRow(301L, 503L, "빛"), new ConceptRow(301L, 501L, "광합성"),
                new ConceptRow(301L, 501L, "엽록체")), repository.findUnlockedConcepts(101, 401));

        // 같은 원본 자료를 쓰는 다른 회원의 공개 기록은 섞이지 않고, 남의 과목은 조회되지 않는다.
        assertEquals(List.of(new ConceptRow(301L, 502L, "세포 호흡")), repository.findUnlockedConcepts(102, 402));
        assertTrue(repository.findUnlockedConcepts(102, 401).isEmpty());
    }

    // DB의 개념과 AI 서버의 관계가 실제로 이어져 노트에 나오는지 확인한다. (DOC-011)
    @Test
    void noteLinksOnlyUnlockedPreviousChapter() {
        db.update("""
                INSERT INTO tbl_subtopic_concept (subtopic_id, concept_key)
                VALUES (503,'빛'), (501,'광합성'), (502,'세포 호흡')
                """);
        db.update("UPDATE tbl_subject_progress SET current_subtopic_id=501 WHERE progress_id=601");
        db.update("INSERT INTO tbl_chapter_unlock(progress_id,subtopic_id) VALUES (601,501)");
        // 회원 과목 번호 401이 아니라 공통 자료 번호 301로 물어봐야 이 결과를 받는다.
        when(conceptGraphClient.getConceptGraph(301)).thenReturn(new ConceptGraphResponse("301", "1",
                List.of(new Concept("빛", "빛"), new Concept("광합성", "광합성"), new Concept("세포 호흡", "세포 호흡")),
                List.of(new Prerequisite("빛", "광합성"), new Prerequisite("광합성", "세포 호흡")),
                List.of(new Hierarchy("빛", "광합성"), new Hierarchy("세포 호흡", "광합성")),
                List.of(new Confusion("광합성", "빛"), new Confusion("광합성", "세포 호흡")),
                List.of(), List.of()));

        // 앞 장(503)이 아직 공개되지 않았으면 관계가 있어도 보여 주지 않는다.
        assertTrue(notes.read(101, 201, 401).links().isEmpty());

        // 공개한 뒤에는 앞 장만 연결된다. 뒤 장(502)과의 관계는 "이전 단원"이 아니므로 나오지 않는다.
        db.update("INSERT INTO tbl_chapter_unlock(progress_id,subtopic_id) VALUES (601,503)");
        // 같은 두 개념 사이에 관계가 여러 종류면 종류마다 하나씩 보여 준다.
        assertEquals(List.of(new Link("503", "PREREQUISITE", "빛 → 광합성의 선행 개념"),
                        new Link("503", "HIERARCHY", "빛 → 광합성의 상위 개념"),
                        new Link("503", "CONFUSION", "광합성 ↔ 빛, 헷갈리기 쉬운 개념")),
                notes.read(101, 201, 401).links());
    }

    @Test
    void callsAiServerOutsideTransactionEvenWhenCallerHasOne() {
        db.update("INSERT INTO tbl_subtopic_concept (subtopic_id, concept_key) VALUES (503,'빛'), (501,'광합성')");
        db.update("UPDATE tbl_subject_progress SET current_subtopic_id=501 WHERE progress_id=601");
        db.update("INSERT INTO tbl_chapter_unlock(progress_id,subtopic_id) VALUES (601,501),(601,503)");
        // AI 서버를 부르는 순간 트랜잭션이 열려 있는지 기록한다. 처음 값을 true로 두어 호출이 없었던 경우도 잡아낸다.
        AtomicBoolean activeWhileCalling = new AtomicBoolean(true);
        when(conceptGraphClient.getConceptGraph(301)).thenAnswer(call -> {
            activeWhileCalling.set(TransactionSynchronizationManager.isActualTransactionActive());
            return new ConceptGraphResponse("301", "1", List.of(new Concept("빛", "빛"), new Concept("광합성", "광합성")),
                    List.of(new Prerequisite("빛", "광합성")), List.of(), List.of(), List.of(), List.of());
        });

        // 나중에 다른 @Transactional 서비스가 노트 열람을 부르는 상황이다. notes는 실제 Spring 프록시를 거친 객체다.
        transaction.executeWithoutResult(status -> {
            assertEquals(1, notes.read(101, 201, 401).links().size());
            // 노트를 다 읽은 뒤에는 멈췄던 바깥 트랜잭션이 다시 이어져야 한다.
            assertTrue(TransactionSynchronizationManager.isActualTransactionActive());
        });

        assertFalse(activeWhileCalling.get());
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
