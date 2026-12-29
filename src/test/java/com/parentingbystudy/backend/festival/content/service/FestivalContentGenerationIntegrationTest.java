package com.parentingbystudy.backend.festival.content.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.parentingbystudy.backend.debug.dto.request.DebugFestivalRunRequest;
import com.parentingbystudy.backend.debug.service.DebugFestivalRunService;
import com.parentingbystudy.backend.festival.bracket.service.FestivalBracketService;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.service.FestivalSelectionService;
import com.parentingbystudy.backend.festival.play.dto.request.PinpointSubmitRequest;
import com.parentingbystudy.backend.festival.play.dto.request.SpeedBellStrikeRequest;
import com.parentingbystudy.backend.festival.play.dto.request.SpeedBingoSubmitRequest;
import com.parentingbystudy.backend.festival.play.dto.request.WordPuzzleSubmitRequest;
import com.parentingbystudy.backend.festival.play.service.PinpointQueryService;
import com.parentingbystudy.backend.festival.play.service.PinpointSubmissionService;
import com.parentingbystudy.backend.festival.play.service.SpeedBellQueryService;
import com.parentingbystudy.backend.festival.play.service.SpeedBellSubmissionService;
import com.parentingbystudy.backend.festival.play.service.SpeedBingoQueryService;
import com.parentingbystudy.backend.festival.play.service.SpeedBingoSubmissionService;
import com.parentingbystudy.backend.festival.play.service.WordPuzzleQueryService;
import com.parentingbystudy.backend.festival.play.service.WordPuzzleSubmissionService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.integration.ai.client.FestivalContentClient;
import com.parentingbystudy.backend.integration.ai.dto.FestivalContentRequest;
import com.parentingbystudy.backend.integration.ai.dto.FestivalContentResponse;
import com.parentingbystudy.backend.integration.ai.dto.FestivalContentResponse.Chip;
import com.parentingbystudy.backend.integration.ai.dto.FestivalContentResponse.Content;
import com.parentingbystudy.backend.integration.ai.dto.FestivalContentResponse.Evidence;
import com.parentingbystudy.backend.integration.ai.dto.FestivalContentResponse.Pair;
import com.parentingbystudy.backend.integration.ai.dto.FestivalContentResponse.Problem;
import com.parentingbystudy.backend.integration.ai.dto.FestivalContentResponse.Sentence;
import com.parentingbystudy.backend.integration.ai.dto.FestivalContentResponse.Source;
import com.parentingbystudy.backend.integration.ai.dto.FestivalContentResponse.Term;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

// 종목 선택부터 문제 저장·조회·제출·다음 라운드까지의 통합 테스트. AI 서버 응답만 대체한다. (AI-API-004)
@SpringBootTest(properties = "app.festival-content.retry-delays=0s,0s,0s")
@Import(FestivalContentGenerationIntegrationTest.PostgresTestConfig.class)
class FestivalContentGenerationIntegrationTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class PostgresTestConfig {

        @Bean
        @ServiceConnection
        PostgreSQLContainer postgresContainer() {
            return new PostgreSQLContainer(
                    DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"));
        }
    }

    @MockitoBean
    private FestivalContentClient client;

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private FestivalContentRunService runService;
    @Autowired
    private FestivalSelectionService selectionService;
    @Autowired
    private FestivalContentRetryService retryService;
    @Autowired
    private DebugFestivalRunService debugRunService;
    @Autowired
    private FestivalBracketService bracketService;
    @Autowired
    private SpeedBingoQueryService bingoQuery;
    @Autowired
    private SpeedBingoSubmissionService bingoSubmission;
    @Autowired
    private PinpointQueryService pinpointQuery;
    @Autowired
    private PinpointSubmissionService pinpointSubmission;
    @Autowired
    private SpeedBellQueryService bellQuery;
    @Autowired
    private SpeedBellSubmissionService bellSubmission;
    @Autowired
    private WordPuzzleQueryService puzzleQuery;
    @Autowired
    private WordPuzzleSubmissionService puzzleSubmission;

    private long member;
    private long game;
    private long progress;
    private long firstSubtopic;
    private long secondSubtopic;
    private long unlinkedLocator;
    private long linkedLocator;

    @BeforeEach
    void setUp() {
        // 다른 테스트의 수확제가 생성 대상에 섞이지 않도록 종료한다.
        jdbc.update("UPDATE tbl_festival SET content_state = 'FAILED' WHERE content_state IS NOT NULL");
        for (int no = 1; no <= 7; no++) {
            jdbc.update("INSERT INTO tbl_festival_opponent (display_name) VALUES (?) ON CONFLICT DO NOTHING", "상대" + no);
        }
        member = insert("""
                INSERT INTO tbl_member (email, nickname, terms_agreed_at, privacy_agreed_at, free_hint_next_reset_at)
                VALUES (?, ?, now(), now(), now()) RETURNING member_id
                """, UUID.randomUUID() + "@example.test", UUID.randomUUID().toString().substring(0, 8));
        game = insert("""
                INSERT INTO tbl_daughter (member_id, daughter_name, birth_month, birth_day,
                    lifecycle_state, current_game_year, current_game_month)
                VALUES (?, '하나', 3, 15, 'RAISING', 2, 10) RETURNING daughter_id
                """, member);
        long source = insert("""
                INSERT INTO tbl_source (content_hash, file_format, size_bytes)
                VALUES (repeat(md5(?), 2), 'TXT', 100) RETURNING source_id
                """, UUID.randomUUID().toString());
        long material = insert("""
                INSERT INTO tbl_member_material (member_id, source_id, material_name)
                VALUES (?, ?, '자료') RETURNING material_id
                """, member, source);
        progress = insert("INSERT INTO tbl_subject_progress (material_id) VALUES (?) RETURNING progress_id", material);
        firstSubtopic = insertSubtopic(source, 1);
        secondSubtopic = insertSubtopic(source, 2);
        unlinkedLocator = insertLocator(source, 1);
        linkedLocator = insertLocator(source, 2);
        long block = insert("""
                INSERT INTO tbl_note_block (subtopic_id, block_no, block_type, render_payload)
                VALUES (?, 1, 'SUMMARY', '{}') RETURNING block_id
                """, secondSubtopic);
        jdbc.update("INSERT INTO tbl_note_block_evidence VALUES (?, ?, '발췌')", block, linkedLocator);
    }

    @ParameterizedTest
    @EnumSource(FestivalEventKind.class)
    @DisplayName("종목을 고르면 문제를 저장해 바로 풀 수 있고, 이기면 다음 라운드 문제를 새로 만든다")
    void generatesPlayableContentForEachRound(FestivalEventKind eventKind) {
        learn(2, 3, firstSubtopic, "COMPLETED");
        learn(2, 4, secondSubtopic, "COMPLETED");
        given(client.generate(any())).willAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            return response(eventKind, content(eventKind));
        });

        selectionService.selectEvent(member, game, 2, eventKind.name());
        assertThat(contentState()).isEqualTo("PROCESSING");

        runService.runPending();

        assertThat(contentState()).isEqualTo("COMPLETED");
        long quarterfinal = currentMatch();
        assertStored(eventKind, quarterfinal);
        assertPlayable(eventKind, quarterfinal);

        bracketService.recordDaughterMatchResult(festival(), quarterfinal, 2, 0, true);
        assertThat(contentState()).isEqualTo("PROCESSING");
        runService.runPending();

        long semifinal = currentMatch();
        assertThat(semifinal).isNotEqualTo(quarterfinal);
        assertThat(contentState()).isEqualTo("COMPLETED");
        assertStored(eventKind, semifinal);

        runService.runPending();
        verify(client, times(2)).generate(any());
    }

    @Test
    @DisplayName("전년도 11월부터 올해 10월까지 완료한 소주제만 요청한다")
    void requestsOnlyLearnedSubtopicsInPeriod() {
        learn(1, 9, firstSubtopic, "COMPLETED");
        learn(1, 11, secondSubtopic, "COMPLETED");
        learn(2, 5, firstSubtopic, "NOT_STARTED");

        assertThat(requestedSubtopicIds()).containsExactly(String.valueOf(secondSubtopic));
    }

    @Test
    @DisplayName("학습 이력이 없으면 가장 먼저 올린 자료의 첫 소주제로 요청한다")
    void requestsFirstUploadedSubtopicWithoutHistory() {
        assertThat(requestedSubtopicIds()).containsExactly(String.valueOf(firstSubtopic));
    }

    @Test
    @DisplayName("AI 장애가 이어지면 3번 재시도한 뒤 최종 실패로 바꾸고, 다시 만들기로 복구한다")
    void failsAfterRetriesAndRecovers() {
        willThrow(new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE)).given(client).generate(any());
        selectionService.selectEvent(member, game, 2, "PINPOINT");

        for (int retry = 1; retry <= 3; retry++) {
            runService.runPending();
            assertThat(contentState()).isEqualTo("PROCESSING");
            assertThat(festivalColumn("content_retry_count")).isEqualTo(String.valueOf(retry));
        }
        runService.runPending();
        assertThat(contentState()).isEqualTo("FAILED");
        assertThat(festivalColumn("content_failure_step")).isEqualTo("GENERATION");
        assertThat(festivalColumn("content_failure_reason")).isNotBlank();
        runService.runPending();
        verify(client, times(4)).generate(any());

        doReturn(response(FestivalEventKind.PINPOINT, content(FestivalEventKind.PINPOINT)))
                .when(client).generate(any());
        retryService.retryContent(member, game, 2);
        runService.runPending();
        assertThat(contentState()).isEqualTo("COMPLETED");
    }

    @Test
    @DisplayName("인증 오류 등 재시도할 수 없는 AI 오류는 대기 없이 즉시 최종 실패로 바꾼다")
    void failsImmediatelyOnNonRetryableAiError() {
        willThrow(new BusinessException(ErrorCode.SERVICE_AUTH_FAILED)).given(client).generate(any());
        selectionService.selectEvent(member, game, 2, "PINPOINT");

        runService.runPending();

        assertThat(contentState()).isEqualTo("FAILED");
        assertThat(festivalColumn("content_retry_count")).isEqualTo("0");
        assertThat(festivalColumn("content_failure_step")).isEqualTo("GENERATION");
        runService.runPending();
        verify(client, times(1)).generate(any());

        doReturn(response(FestivalEventKind.PINPOINT, content(FestivalEventKind.PINPOINT)))
                .when(client).generate(any());
        retryService.retryContent(member, game, 2);
        runService.runPending();
        assertThat(contentState()).isEqualTo("COMPLETED");
    }

    @Test
    @DisplayName("출제할 자료와 소주제가 전혀 없으면 AI를 호출하지 않고 즉시 최종 실패로 바꾼다")
    void failsImmediatelyWhenNoSubtopicExists() {
        jdbc.update("DELETE FROM tbl_member_material WHERE member_id = ?", member);
        selectionService.selectEvent(member, game, 2, "PINPOINT");

        runService.runPending();

        assertThat(contentState()).isEqualTo("FAILED");
        assertThat(festivalColumn("content_retry_count")).isEqualTo("0");
        assertThat(festivalColumn("content_failure_step")).isEqualTo("SCOPE_LOOKUP");
        assertThat(festivalColumn("content_failure_reason")).isEqualTo("출제할 학습 자료가 없습니다.");
        verify(client, never()).generate(any());
    }

    @Test
    @DisplayName("AI 구성 불가(422) 오류는 자동 재시도 후 정상 응답을 받으면 완료로 복구한다")
    void retriesAndRecoversOnUnprocessableAiError() {
        given(client.generate(any()))
                .willThrow(new BusinessException(ErrorCode.AI_INPUT_UNPROCESSABLE))
                .willReturn(response(FestivalEventKind.PINPOINT, content(FestivalEventKind.PINPOINT)));
        selectionService.selectEvent(member, game, 2, "PINPOINT");

        runService.runPending();
        assertThat(contentState()).isEqualTo("PROCESSING");
        assertThat(festivalColumn("content_retry_count")).isEqualTo("1");

        runService.runPending();
        assertThat(contentState()).isEqualTo("COMPLETED");
        verify(client, times(2)).generate(any());
    }

    @Test
    @DisplayName("규격에 맞지 않는 문제는 일부도 저장하지 않고 검증 실패로 재시도한다")
    void storesNothingWhenContentIsInvalid() {
        Content valid = content(FestivalEventKind.WORD_PUZZLE);
        Problem broken = new Problem(null, null, null, null, null, "[빈칸1] [빈칸2]",
                List.of(new Chip("c-1", "가"), new Chip("c-2", "나")), "c-1", "없는 칩", sources());
        given(client.generate(any())).willReturn(response(FestivalEventKind.WORD_PUZZLE, new Content(
                null, null, List.of(valid.problems().get(0), valid.problems().get(1), broken))));
        selectionService.selectEvent(member, game, 2, "WORD_PUZZLE");

        for (int attempt = 0; attempt < 4; attempt++) {
            runService.runPending();
            assertThat(questionCount(currentMatch())).isZero();
        }

        assertThat(contentState()).isEqualTo("FAILED");
        assertThat(festivalColumn("content_failure_step")).isEqualTo("VALIDATION");
    }

    @Test
    @DisplayName("AI 응답을 기다리는 동안 삭제된 수확제에는 결과를 저장하지 않는다")
    void ignoresResultOfReplacedFestival() {
        given(client.generate(any())).willAnswer(invocation -> {
            jdbc.update("DELETE FROM tbl_festival WHERE daughter_id = ?", game);
            return response(FestivalEventKind.SPEED_BELL, content(FestivalEventKind.SPEED_BELL));
        });
        selectionService.selectEvent(member, game, 2, "SPEED_BELL");
        long match = currentMatch();

        runService.runPending();

        assertThat(questionCount(match)).isZero();
    }

    @Test
    @DisplayName("AI 응답을 기다리는 동안 디버그로 종목을 바꾸면 새 종목의 문제만 저장한다")
    void storesOnlyNewEventAfterDebugReplacement() {
        learn(2, 4, secondSubtopic, "COMPLETED");
        given(client.generate(any())).willAnswer(invocation -> {
            debugRunService.runFestival(member, game, UUID.randomUUID().toString(),
                    new DebugFestivalRunRequest(FestivalEventKind.PINPOINT));
            return response(FestivalEventKind.SPEED_BELL, content(FestivalEventKind.SPEED_BELL));
        }).willReturn(response(FestivalEventKind.PINPOINT, content(FestivalEventKind.PINPOINT)));
        selectionService.selectEvent(member, game, 2, "SPEED_BELL");
        long replacedMatch = currentMatch();

        runService.runPending();

        long newMatch = currentMatch();
        assertThat(newMatch).isNotEqualTo(replacedMatch);
        assertThat(questionCount(newMatch)).isZero();
        assertThat(contentState()).isEqualTo("PROCESSING");
        assertThat(festivalColumn("content_retry_count")).isEqualTo("0");

        runService.runPending();

        assertThat(contentState()).isEqualTo("COMPLETED");
        assertThat(questionCount(replacedMatch)).isZero();
        assertStored(FestivalEventKind.PINPOINT, newMatch);
    }

    private List<String> requestedSubtopicIds() {
        given(client.generate(any()))
                .willReturn(response(FestivalEventKind.PINPOINT, content(FestivalEventKind.PINPOINT)));
        selectionService.selectEvent(member, game, 2, "PINPOINT");
        runService.runPending();
        ArgumentCaptor<FestivalContentRequest> request = ArgumentCaptor.forClass(FestivalContentRequest.class);
        verify(client).generate(request.capture());
        assertThat(request.getValue().gameId()).isEqualTo(String.valueOf(game));
        assertThat(request.getValue().year()).isEqualTo(2);
        return request.getValue().subtopicIds();
    }

    private void assertStored(FestivalEventKind eventKind, long match) {
        int expected = switch (eventKind) {
            case SPEED_BINGO -> 9;
            case SPEED_BELL -> 10;
            case PINPOINT, WORD_PUZZLE -> 3;
        };
        assertThat(questionCount(match)).isEqualTo(expected);
        // 원문 근거가 연결된 소주제로 저장한다.
        assertThat(jdbc.queryForList(
                "SELECT DISTINCT subtopic_id FROM tbl_festival_question WHERE match_id = ?", Long.class, match))
                .containsExactly(secondSubtopic);
        String prompt = eventKind == FestivalEventKind.SPEED_BINGO || eventKind == FestivalEventKind.WORD_PUZZLE
                ? "tbl_festival_question_evidence e ON e.festival_question_id = q.festival_question_id"
                : "tbl_festival_part p ON p.festival_question_id = q.festival_question_id"
                        + " JOIN tbl_festival_part_evidence e ON e.part_id = p.part_id";
        assertThat(jdbc.queryForObject("SELECT count(DISTINCT q.festival_question_id) FROM tbl_festival_question q JOIN "
                + prompt + " WHERE q.match_id = ?", Integer.class, match)).isEqualTo(expected);
    }

    private void assertPlayable(FestivalEventKind eventKind, long match) {
        switch (eventKind) {
            case SPEED_BINGO -> {
                var round = bingoQuery.getSpeedBingoContent(member, game, 2, match).currentRound();
                String cell = solution(Long.parseLong(round.roundId()), "BINGO_CELL", 1);
                assertThat(displayText(cell)).isEqualTo(round.text().replace("설명", "용어"));
                assertThat(bingoSubmission.submitAnswer(member, game, 2, match,
                        new SpeedBingoSubmitRequest(round.roundId(), cell, 100)).correct()).isTrue();
            }
            case PINPOINT -> {
                var problem = pinpointQuery.getPinpointProblem(member, game, 2, match);
                long question = Long.parseLong(problem.problemId());
                String claim = solution(question, "WRONG_CLAIM", 1);
                String evidence = solution(question, "REBUTTAL_EVIDENCE", 1);
                assertThat(displayText(claim)).isEqualTo("틀린 주장");
                assertThat(displayText(evidence)).isEqualTo("정답 근거");
                assertThat(pinpointSubmission.submitAnswer(member, game, 2, match,
                        new PinpointSubmitRequest(problem.problemId(), claim, evidence)).correct()).isTrue();
            }
            case SPEED_BELL -> {
                bellQuery.getSpeedBellContent(member, game, 2, match);
                var round = jdbc.queryForMap("""
                        SELECT q.festival_question_id, p.part_id, p.display_text
                          FROM tbl_festival_question q
                          JOIN tbl_festival_part p USING (festival_question_id)
                         WHERE q.match_id = ? AND q.question_no = 1 AND p.part_kind = 'ANSWER_CARD'
                        """, match);
                boolean matched = "일치".equals(round.get("display_text"));
                assertThat(bellSubmission.submitStrike(member, game, 2, match, new SpeedBellStrikeRequest(
                        round.get("festival_question_id").toString(), round.get("part_id").toString(),
                        "STRIKE", 0)).matched()).isEqualTo(matched);
                assertThat(jdbc.queryForObject("""
                        SELECT count(*) FROM tbl_festival_solution s
                          JOIN tbl_festival_question q USING (festival_question_id) WHERE q.match_id = ?
                        """, Integer.class, match)).isEqualTo(5);
            }
            case WORD_PUZZLE -> {
                var puzzle = puzzleQuery.getPuzzle(member, game, 2, match);
                assertThat(puzzle.template()).isEqualTo("[ ___ ] 다음에 [ ___ ]");
                assertThat(puzzle.chips()).hasSize(4);
                // 문장에 빈칸2가 먼저 나오면 화면의 첫 빈칸 정답은 빈칸2의 칩이다.
                long question = Long.parseLong(puzzle.puzzleId());
                String firstBlank = solution(question, "BLANK_CHIP", 1);
                String secondBlank = solution(question, "BLANK_CHIP", 2);
                assertThat(displayText(firstBlank)).isEqualTo("둘째");
                assertThat(displayText(secondBlank)).isEqualTo("첫째");
                assertThat(puzzleSubmission.submit(member, UUID.randomUUID().toString(), game, 2, match,
                        new WordPuzzleSubmitRequest(puzzle.puzzleId(), List.of(
                                new WordPuzzleSubmitRequest.Placement(1, firstBlank),
                                new WordPuzzleSubmitRequest.Placement(2, secondBlank))))
                        .body().get("correct").asBoolean()).isTrue();
            }
        }
    }

    private Content content(FestivalEventKind eventKind) {
        return switch (eventKind) {
            case SPEED_BINGO -> new Content(IntStream.rangeClosed(1, 9)
                    .mapToObj(no -> new Term("용어" + no, "설명" + no, sources())).toList(), null, null);
            case SPEED_BELL -> new Content(null, IntStream.rangeClosed(1, 10)
                    .mapToObj(no -> new Pair("질문" + no, no <= 5 ? "일치" : "불일치", no <= 5, sources())).toList(), null);
            case PINPOINT -> new Content(null, null, List.of(pinpoint(), pinpoint(), pinpoint()));
            case WORD_PUZZLE -> new Content(null, null, List.of(puzzle(), puzzle(), puzzle()));
        };
    }

    private Problem pinpoint() {
        return new Problem(
                List.of(new Sentence("s-1", "주장1"), new Sentence("s-2", "틀린 주장"), new Sentence("s-3", "주장3")),
                "s-2",
                List.of(new Evidence("e-1", "정답 근거", sources()), new Evidence("e-2", "다른 근거", sources())),
                "e-1", "해설", null, null, null, null, null);
    }

    private Problem puzzle() {
        return new Problem(null, null, null, null, null, "[빈칸2] 다음에 [빈칸1]",
                List.of(new Chip("c-1", "첫째"), new Chip("c-2", "둘째"), new Chip("c-3", "셋째"), new Chip("c-4", "넷째")),
                "c-1", "c-2", sources());
    }

    // 소주제와 연결되지 않은 위치가 먼저 와도 연결된 위치로 소주제를 찾는지 함께 확인한다.
    private List<Source> sources() {
        return List.of(new Source("1", String.valueOf(unlinkedLocator), "p.1"),
                new Source("1", String.valueOf(linkedLocator), "p.2"));
    }

    private static FestivalContentResponse response(FestivalEventKind eventKind, Content content) {
        return new FestivalContentResponse(2, eventKind.name(), content);
    }

    private void learn(int year, int month, long subtopic, String status) {
        long plan = insert("""
                INSERT INTO tbl_month_plan (daughter_id, game_year, game_month, plan_state)
                VALUES (?, ?, ?, 'IN_PROGRESS') RETURNING month_plan_id
                """, game, year, month);
        jdbc.update("""
                INSERT INTO tbl_action_slot (month_plan_id, slot_no, activity_type, progress_id, subtopic_id, status_code)
                VALUES (?, 1, 'FLASHCARD', ?, ?, ?)
                """, plan, progress, subtopic, status);
    }

    private long insertSubtopic(long source, int sortNo) {
        return insert("""
                INSERT INTO tbl_subtopic (source_id, subtopic_title, sort_no) VALUES (?, '소주제', ?) RETURNING subtopic_id
                """, source, sortNo);
    }

    private long insertLocator(long source, int pageNo) {
        return insert("INSERT INTO tbl_source_locator (source_id, page_no) VALUES (?, ?) RETURNING locator_id",
                source, pageNo);
    }

    private long insert(String sql, Object... arguments) {
        return jdbc.queryForObject(sql, Long.class, arguments);
    }

    private long festival() {
        return insert("SELECT festival_id FROM tbl_festival WHERE daughter_id = ?", game);
    }

    private String contentState() {
        return festivalColumn("content_state");
    }

    private String festivalColumn(String column) {
        return jdbc.queryForObject(
                "SELECT " + column + "::text FROM tbl_festival WHERE daughter_id = ?", String.class, game);
    }

    private long currentMatch() {
        return insert("""
                SELECT match_id FROM tbl_festival_match JOIN tbl_festival USING (festival_id)
                 WHERE daughter_id = ? AND match_state = 'IN_PROGRESS'
                """, game);
    }

    private int questionCount(long match) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM tbl_festival_question WHERE match_id = ?", Integer.class, match);
    }

    private String solution(long question, String role, int slot) {
        return jdbc.queryForObject("""
                SELECT part_id::text FROM tbl_festival_solution
                 WHERE festival_question_id = ? AND answer_role = ? AND answer_slot = ?
                """, String.class, question, role, slot);
    }

    private String displayText(String part) {
        return jdbc.queryForObject(
                "SELECT display_text FROM tbl_festival_part WHERE part_id = ?", String.class, Long.valueOf(part));
    }
}
