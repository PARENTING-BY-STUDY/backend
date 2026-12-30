package com.parentingbystudy.backend.learning.content.service;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.integration.ai.client.ConceptGraphClient;
import com.parentingbystudy.backend.integration.ai.dto.ConceptGraphResponse;
import com.parentingbystudy.backend.integration.ai.dto.ConceptGraphResponse.Concept;
import com.parentingbystudy.backend.integration.ai.dto.ConceptGraphResponse.Confusion;
import com.parentingbystudy.backend.integration.ai.dto.ConceptGraphResponse.Hierarchy;
import com.parentingbystudy.backend.integration.ai.dto.ConceptGraphResponse.Prerequisite;
import com.parentingbystudy.backend.learning.content.dto.response.LearningNoteResponse;
import com.parentingbystudy.backend.learning.content.dto.response.LearningNoteResponse.Link;
import com.parentingbystudy.backend.learning.content.repository.LearningNoteRepository;
import com.parentingbystudy.backend.learning.content.repository.LearningNoteRepository.BlockRow;
import com.parentingbystudy.backend.learning.content.repository.LearningNoteRepository.ConceptRow;
import com.parentingbystudy.backend.learning.content.repository.LearningNoteRepository.Subject;
import com.parentingbystudy.backend.learning.progress.repository.SubtopicEntryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

// 노트 열람 중 "이전 단원 연결"을 만드는 흐름만 확인한다. (DOC-011)
// DB와 AI 서버는 가짜로 대신한다. 실제 SQL은 LearningNoteIntegrationTest에서 확인한다.
class LearningNoteServiceTest {

    // 회원 10, 게임 20, 회원 과목 30, 공통 자료 301. 장은 90(앞 장)과 91(지금 배우는 장)이다.
    private static final long MEMBER = 10;
    private static final long GAME = 20;
    private static final long DOCUMENT = 30;
    private static final long SOURCE = 301;

    private final SubtopicEntryRepository entries = mock(SubtopicEntryRepository.class);
    private final LearningNoteRepository notes = mock(LearningNoteRepository.class);
    private final ConceptGraphClient client = mock(ConceptGraphClient.class);
    private final RecordingTransactionManager transactions = new RecordingTransactionManager();
    private final LearningNoteService service = new LearningNoteService(entries, notes, client, transactions);

    // 두 장이 모두 공개되어 정상적으로 열리는 노트를 기본 상태로 둔다. 각 테스트는 필요한 부분만 바꾼다.
    @BeforeEach
    void prepareReadableNote() {
        when(entries.ownsGame(MEMBER, GAME)).thenReturn(true);
        when(notes.findSubject(DOCUMENT)).thenReturn(Optional.of(new Subject(MEMBER, false, 91L)));
        when(notes.findUnlockedBlocks(MEMBER, DOCUMENT)).thenReturn(List.of(block(90, 1), block(91, 2)));
        when(notes.findUnlockedConcepts(MEMBER, DOCUMENT)).thenReturn(List.of(
                new ConceptRow(SOURCE, 90L, "atp"), new ConceptRow(SOURCE, 91L, "광합성")));
    }

    @Test
    void linksPreviousChapterUsingConceptNames() {
        // 관계에는 키("atp")만 있지만, 화면에는 concepts에 있는 이름("ATP")이 나와야 한다.
        when(client.getConceptGraph(SOURCE)).thenReturn(graph(new Prerequisite("atp", "광합성")));

        LearningNoteResponse note = read();

        assertEquals(List.of(new Link("90", "PREREQUISITE", "ATP → 광합성의 선행 개념")), note.links());
        assertEquals("91", note.currentChapterId());
        assertEquals(2, note.chapters().size());
    }

    @Test
    void linksHierarchyAndConfusionRelations() {
        // 상하위는 넓은 개념(ATP)에서 화살표가 나가고, 혼동은 양쪽 화살표로 나온다.
        // 혼동 관계는 현재 장의 개념이 앞에 와도(광합성, atp) 이전 장 90을 찾아내야 한다.
        when(client.getConceptGraph(SOURCE)).thenReturn(graph(List.of(),
                List.of(new Hierarchy("atp", "광합성")), List.of(new Confusion("광합성", "atp"))));

        assertEquals(List.of(new Link("90", "HIERARCHY", "ATP → 광합성의 상위 개념"),
                new Link("90", "CONFUSION", "광합성 ↔ ATP, 헷갈리기 쉬운 개념")), read().links());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "\"hierarchies\": null, \"confusions\": null,"})
    void readsOldAiResponseWithoutNewRelations(String newFields) {
        // 두 항목을 아직 보내지 않는 예전 AI 서버의 응답이다. 항목이 아예 없는 경우와 null인 경우를 모두 확인한다.
        // 오류로 처리되면 선행 관계까지 사라지므로, 빈 목록으로 보고 선행 관계는 그대로 보여 주어야 한다.
        ConceptGraphResponse old = JsonMapper.builder().build().readValue("""
                {"documentId": "301", "sourceAttemptId": "1",
                 "concepts": [{"key": "atp", "name": "ATP"}, {"key": "광합성", "name": "광합성"}],
                 "prerequisites": [{"beforeKey": "atp", "afterKey": "광합성"}], %s
                 "sourceUnits": [], "unitCandidates": []}
                """.formatted(newFields), ConceptGraphResponse.class);
        when(client.getConceptGraph(SOURCE)).thenReturn(old);

        assertEquals(List.of(), old.hierarchies());
        assertEquals(List.of(), old.confusions());
        assertEquals(List.of(new Link("90", "PREREQUISITE", "ATP → 광합성의 선행 개념")), read().links());
    }

    @Test
    void returnsNoLinksWhenThereIsNoRelation() {
        // 순서만 앞뒤인 두 장을 임의로 연결하지 않는다.
        when(client.getConceptGraph(SOURCE)).thenReturn(graph());

        assertTrue(read().links().isEmpty());
    }

    @Test
    void ignoresRelationToChapterThatIsNotUnlocked() {
        // "삼투"는 관계에는 있지만 공개된 장의 개념 목록에는 없다. 아직 배우지 않은 내용이 노트에 새어 나오면 안 된다.
        // 상하위·혼동 관계도 같은 규칙을 따라야 한다.
        when(client.getConceptGraph(SOURCE)).thenReturn(graph(List.of(new Prerequisite("삼투", "광합성")),
                List.of(new Hierarchy("삼투", "광합성")), List.of(new Confusion("광합성", "삼투"))));

        assertTrue(read().links().isEmpty());
    }

    @Test
    void skipsRelationWhoseConceptNameIsMissing() {
        // concepts에 없는 키가 섞여 와도 "null → 광합성"을 보여 주지 않고, 정상 관계는 그대로 남긴다.
        when(notes.findUnlockedConcepts(MEMBER, DOCUMENT)).thenReturn(List.of(new ConceptRow(SOURCE, 90L, "atp"),
                new ConceptRow(SOURCE, 90L, "이름 없음"), new ConceptRow(SOURCE, 91L, "광합성")));
        when(client.getConceptGraph(SOURCE)).thenReturn(
                graph(new Prerequisite("이름 없음", "광합성"), new Prerequisite("atp", "광합성")));

        assertEquals(List.of(new Link("90", "PREREQUISITE", "ATP → 광합성의 선행 개념")), read().links());
    }

    @Test
    void opensNoteWithoutLinksWhenAiServerFails() {
        // AI 서버가 꺼져 있어도 본문은 그대로 열리고 연결만 비어 있어야 한다.
        when(client.getConceptGraph(SOURCE)).thenThrow(new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE));

        LearningNoteResponse note = read();

        assertEquals(2, note.chapters().size());
        assertTrue(note.links().isEmpty());
    }

    @Test
    void opensNoteWithoutLinksWhenAiResponseIsBroken() {
        // 응답은 왔지만 목록이 빠져 변환하다 실패하는 경우도 같은 규칙을 따른다.
        when(client.getConceptGraph(SOURCE)).thenReturn(new ConceptGraphResponse("301", "1",
                null, null, null, null, null, null));

        LearningNoteResponse note = read();

        assertEquals(2, note.chapters().size());
        assertTrue(note.links().isEmpty());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"302", "30", ""})
    void opensNoteWithoutLinksWhenResponseIsForAnotherSource(String documentId) {
        // 자료 301을 물었는데 다른 자료(302)의 결과가 오거나 번호가 없는(null) 경우다. 30은 회원 과목 번호를 잘못 담은 경우다.
        // 개념 키와 관계는 정상일 때와 똑같이 두어, 번호를 확인하지 않으면 잘못된 연결이 생기는 상황을 만든다.
        // 세 종류의 관계를 모두 넣어, 번호가 다르면 어느 것도 노트에 나오지 않는지 확인한다.
        ConceptGraphResponse valid = graph(List.of(new Prerequisite("atp", "광합성")),
                List.of(new Hierarchy("atp", "광합성")), List.of(new Confusion("atp", "광합성")));
        when(client.getConceptGraph(SOURCE)).thenReturn(new ConceptGraphResponse(documentId, valid.sourceAttemptId(),
                valid.concepts(), valid.prerequisites(), valid.hierarchies(), valid.confusions(),
                List.of(), List.of()));

        LearningNoteResponse note = read();

        // 노트 본문과 공개된 장은 그대로 열리고 연결만 비어 있어야 한다.
        assertEquals("91", note.currentChapterId());
        assertEquals(List.of("90", "91"), note.chapters().stream().map(chapter -> chapter.chapterId()).toList());
        assertTrue(note.links().isEmpty());
    }

    @Test
    void doesNotCallAiServerWithoutConceptsOnBothSides() {
        // 첫 단원이라 이전 장이 없는 경우
        when(notes.findUnlockedConcepts(MEMBER, DOCUMENT)).thenReturn(List.of(new ConceptRow(SOURCE, 91L, "광합성")));
        assertTrue(read().links().isEmpty());
        // 현재 장의 개념이 아직 저장되지 않은 경우
        when(notes.findUnlockedConcepts(MEMBER, DOCUMENT)).thenReturn(List.of(new ConceptRow(SOURCE, 90L, "atp")));
        assertTrue(read().links().isEmpty());

        // 어차피 연결이 없으므로 AI 응답을 기다리느라 노트가 늦게 열리지 않아야 한다.
        verifyNoInteractions(client);
    }

    @Test
    void callsAiServerOnlyAfterDatabaseTransactionEnds() {
        // DB를 읽는 순간에는 트랜잭션이 열려 있어야 한다.
        AtomicBoolean activeWhileReading = new AtomicBoolean();
        when(notes.findUnlockedConcepts(MEMBER, DOCUMENT)).thenAnswer(call -> {
            activeWhileReading.set(TransactionSynchronizationManager.isActualTransactionActive());
            return List.of(new ConceptRow(SOURCE, 90L, "atp"), new ConceptRow(SOURCE, 91L, "광합성"));
        });
        // AI 서버를 부르는 순간에는 이미 닫혀 있어야 한다. 처음 값을 true로 두어 호출이 없었던 경우도 잡아낸다.
        AtomicBoolean activeWhileCalling = new AtomicBoolean(true);
        when(client.getConceptGraph(SOURCE)).thenAnswer(call -> {
            activeWhileCalling.set(TransactionSynchronizationManager.isActualTransactionActive());
            return graph();
        });

        read();

        assertTrue(activeWhileReading.get());
        assertFalse(activeWhileCalling.get());
        // 트랜잭션을 나누기 전의 설정(읽기 전용, 같은 시점의 값 보장)이 그대로인지도 확인한다.
        assertTrue(transactions.definition.isReadOnly());
        assertEquals(TransactionDefinition.ISOLATION_REPEATABLE_READ, transactions.definition.getIsolationLevel());
    }

    private LearningNoteResponse read() {
        return service.read(MEMBER, GAME, DOCUMENT);
    }

    // 자료 301의 개념 분석 결과. 개념은 고정하고 선행 관계만 테스트마다 바꾼다.
    private static ConceptGraphResponse graph(Prerequisite... prerequisites) {
        return graph(List.of(prerequisites), List.of(), List.of());
    }

    // 상하위·혼동 관계까지 정하는 경우
    private static ConceptGraphResponse graph(List<Prerequisite> prerequisites, List<Hierarchy> hierarchies,
                                              List<Confusion> confusions) {
        return new ConceptGraphResponse("301", "1",
                List.of(new Concept("atp", "ATP"), new Concept("광합성", "광합성"), new Concept("삼투", "삼투")),
                prerequisites, hierarchies, confusions, List.of(), List.of());
    }

    // 본문과 근거가 모두 있는 정상 칸 1개
    private static BlockRow block(long chapterId, int no) {
        return new BlockRow(chapterId, no, "장 " + no, chapterId * 10, "SUMMARY", "내용", 1L, 3, null, null, null, null, "근거 문장");
    }

    // 실제 DB 없이 트랜잭션이 열리고 닫히는 것만 흉내 내고, 어떤 설정으로 열렸는지 기억한다.
    private static class RecordingTransactionManager extends AbstractPlatformTransactionManager {
        private TransactionDefinition definition;

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            this.definition = definition;
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
        }
    }
}
