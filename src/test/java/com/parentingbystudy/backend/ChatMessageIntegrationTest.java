package com.parentingbystudy.backend;

import com.parentingbystudy.backend.auth.service.SessionService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.integration.ai.client.ChatResponseClient;
import com.parentingbystudy.backend.integration.ai.dto.ChatResponseRequest;
import com.parentingbystudy.backend.integration.ai.dto.ChatResponseRequest.RecentRecord;
import com.parentingbystudy.backend.relationship.dto.response.ChatMessageResponse;
import com.parentingbystudy.backend.relationship.dto.response.ChatMessageResponse.Source;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import java.util.List;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "app.jwt.secret=rel002-chat-test-secret-at-least-32bytes")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql("/act009-repository-data.sql")
@Sql(statements = {"DELETE FROM tbl_member WHERE member_id IN (9101, 9102)",
        "DELETE FROM tbl_festival_rank_rule WHERE rank_rule_id = 9850",
        "DELETE FROM tbl_source_chunk WHERE chunk_id = 9818", "DELETE FROM tbl_source_locator WHERE locator_id = 9817", "DELETE FROM tbl_source_processing_attempt WHERE source_id IN (9811, 9812, 9813)", "DELETE FROM tbl_source WHERE source_id IN (9811, 9812, 9813)"},
        executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class ChatMessageIntegrationTest {
    private static final String PATH = "/v1/games/9201/chat/messages";
    private static final String REST = """
            {"topicCard":"WORRY","message":"오늘 어땠어?","slotId":"9403"}
            """;
    private static final String DAILY = """
            {"topicCard":"VILLAGE_NEWS","message":"오늘 어땠어?"}
            """;
    @Autowired MockMvc mvc;
    @Autowired SessionService sessions;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean ChatResponseClient client;
    private String token;

    @BeforeEach
    void setup() {
        token = sessions.issue(9101L);
        when(client.generate(any())).thenReturn(new ChatMessageResponse("잘 지냈어.", List.of()));
    }

    @Test
    void restLimitCountsSuccessfulRequestsAndReplay() throws Exception {
        String key = key();
        send(REST, key).andExpect(status().isOk()).andExpect(jsonPath("$.sources").isEmpty());
        send(REST, key).andExpect(status().isOk());
        send(REST, key()).andExpect(status().isOk());
        send(REST, key()).andExpect(status().isOk());
        send(REST, key()).andExpect(status().isConflict()).andExpect(jsonPath("$.businessCode").value("CHAT_LIMIT_REACHED"));
        verify(client, times(3)).generate(any());
        assertThat(count("SELECT count(*) FROM tbl_rest_chat WHERE slot_id = 9403")).isEqualTo(3);
        assertThat(count("SELECT count(*) FROM tbl_action_result WHERE slot_id = 9403")).isZero();
    }

    @Test
    void failureRetriesSameRowWithoutCounting() throws Exception {
        when(client.generate(any())).thenThrow(new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE));
        String key = key();
        send(REST, key).andExpect(status().isServiceUnavailable());
        verify(client, times(4)).generate(any());
        assertThat(count("SELECT count(*) FROM tbl_chat WHERE daughter_id=9201 AND answer_state='FAILED' AND auto_retry_count=3")).isEqualTo(1);
        doReturn(new ChatMessageResponse("괜찮아.", List.of())).when(client).generate(any());
        send(REST, key).andExpect(status().isOk());
        assertThat(count("SELECT count(*) FROM tbl_chat WHERE daughter_id=9201 AND answer_state='SUCCEEDED' AND auto_retry_count=0")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM tbl_chat WHERE daughter_id=9201")).isEqualTo(1);
    }

    @Test
    void invalidAiQuestionDoesNotRetry() throws Exception {
        when(client.generate(any())).thenThrow(new BusinessException(ErrorCode.CHAT_MESSAGE_INVALID));
        send(REST, key()).andExpect(status().isBadRequest()).andExpect(jsonPath("$.businessCode").value("CHAT_MESSAGE_INVALID"));
        verify(client).generate(any());
        assertThat(count("SELECT count(*) FROM tbl_chat WHERE daughter_id=9201 AND answer_state='FAILED' AND auto_retry_count=0")).isEqualTo(1);
    }

    @Test
    void autoLinksInProgressRestAndProvidesDailyContext() throws Exception {
        jdbc.update("UPDATE tbl_action_slot SET status_code='IN_PROGRESS', initial_stress=50 WHERE slot_id=9403");
        send(DAILY, key()).andExpect(status().isOk());
        assertThat(count("SELECT count(*) FROM tbl_rest_chat WHERE slot_id=9403")).isEqualTo(1);
        verify(client).generate(argThat(request -> request.documentIds().isEmpty()
                && request.gameYear() == 1 && request.gameMonth() == 2
                && request.recentRecords().size() == 2 && request.emotion().equals("NEUTRAL")));
    }

    @Test
    void sendsExactRecordedEmotionPeriodsWithinFiveRecentRecords() throws Exception {
        jdbc.update("UPDATE tbl_daughter SET current_game_year=3, current_game_month=8 WHERE daughter_id=9201");
        jdbc.update("UPDATE tbl_action_result SET applied_at=CURRENT_TIMESTAMP - INTERVAL '8 days' WHERE slot_id=9401");
        jdbc.update("UPDATE tbl_action_result SET applied_at=CURRENT_TIMESTAMP - INTERVAL '4 days' WHERE slot_id=9402");
        jdbc.update("""
                INSERT INTO tbl_emotion_assessment(daughter_id, emotion_code, game_year, game_month, assessed_at)
                VALUES
                    (9201, 'NEUTRAL', 1, 1, CURRENT_TIMESTAMP - INTERVAL '9 days'),
                    (9201, 'HAPPY', 1, 11, CURRENT_TIMESTAMP - INTERVAL '2 days'),
                    (9201, 'HAPPY', 2, 1, CURRENT_TIMESTAMP - INTERVAL '36 hours'),
                    (9201, 'ANGRY', 2, 3, CURRENT_TIMESTAMP - INTERVAL '1 day'),
                    (9201, 'DEPRESSED', 3, 7, CURRENT_TIMESTAMP - INTERVAL '12 hours'),
                    (9202, 'NEUTRAL', 1, 1, CURRENT_TIMESTAMP - INTERVAL '2 hours'),
                    (9202, 'HAPPY', 1, 2, CURRENT_TIMESTAMP - INTERVAL '1 hour')
                """);
        long rankRuleId = jdbc.queryForObject("""
                INSERT INTO tbl_festival_rank_rule(rank_rule_id, place_code, grade_code, stat_bonus, gold_bonus)
                VALUES (9850, 'WINNER', 'S', 3, 600)
                ON CONFLICT (place_code) DO UPDATE SET place_code=EXCLUDED.place_code
                RETURNING rank_rule_id
                """, Long.class);
        long festivalId = jdbc.queryForObject("""
                INSERT INTO tbl_festival(daughter_id, game_year, event_kind, festival_state, content_state)
                VALUES (9201, 1, 'SPEED_BINGO', 'COMPLETED', 'COMPLETED')
                RETURNING festival_id
                """, Long.class);
        jdbc.update("""
                INSERT INTO tbl_festival_result(festival_id, rank_rule_id, finalized_at)
                VALUES (?, ?, CURRENT_TIMESTAMP - INTERVAL '3 days')
                """, festivalId, rankRuleId);

        send(DAILY, key()).andExpect(status().isOk());

        var request = org.mockito.ArgumentCaptor.forClass(ChatResponseRequest.class);
        verify(client).generate(request.capture());
        assertThat(request.getValue().gameYear()).isEqualTo(3);
        assertThat(request.getValue().gameMonth()).isEqualTo(8);
        assertThat(request.getValue().emotion()).isEqualTo("DEPRESSED");
        assertThat(request.getValue().recentRecords()).containsExactly(
                new RecentRecord("EMOTION", 3, 7, "DEPRESSED 감정으로 변화"),
                new RecentRecord("EMOTION", 2, 3, "ANGRY 감정으로 변화"),
                new RecentRecord("EMOTION", 1, 11, "HAPPY 감정으로 변화"),
                new RecentRecord("FESTIVAL", 1, 10, "SPEED_BINGO 수확제 완료"),
                new RecentRecord("REST", 1, 2, "REST 완료"));
    }

    @Test
    void refusesOtherGameSlotsAndCompletedRest() throws Exception {
        send(REST.replace("9403", "9404"), key()).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode").value("SLOT_NOT_FOUND"));
        send(REST.replace("9403", "9402"), key()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("SLOT_STATE_INVALID"));
        verifyNoInteractions(client);
    }

    @Test
    void checksInputAndIdempotency() throws Exception {
        send(DAILY.replace("VILLAGE_NEWS", "OTHER"), key()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("CHAT_MESSAGE_INVALID"));
        send(DAILY.replace("\"오늘 어땠어?\"", "42"), key()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"));
        String key = key();
        send(DAILY, key).andExpect(status().isOk());
        send(REST, key).andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("IDEMPOTENCY_KEY_REUSED"));
        verify(client).generate(any());
    }

    @Test
    void blocksRunawayAndEnded() throws Exception {
        jdbc.update("UPDATE tbl_daughter SET lifecycle_state='RUNAWAY' WHERE daughter_id=9201");
        send(DAILY, key()).andExpect(status().isConflict()).andExpect(jsonPath("$.businessCode").value("DAUGHTER_RUNAWAY"));
        send(REST, key()).andExpect(status().isConflict()).andExpect(jsonPath("$.businessCode").value("DAUGHTER_RUNAWAY"));
        jdbc.update("UPDATE tbl_daughter SET lifecycle_state='ENDED' WHERE daughter_id=9201");
        send(DAILY, key()).andExpect(status().isConflict()).andExpect(jsonPath("$.businessCode").value("GAME_ENDED"));
        verifyNoInteractions(client);
    }

    @Test
    void studyUsesOnlyReadyUnlockedMaterialAndPersistsEvidence() throws Exception {
        jdbc.update("INSERT INTO tbl_source(source_id,content_hash,file_format,size_bytes) VALUES (9811,repeat('e',64),'TXT',100),(9812,repeat('f',64),'TXT',100),(9813,repeat('d',64),'TXT',100)");
        jdbc.update("""
                INSERT INTO tbl_source_processing_attempt(source_id,stage_code,attempt_no,status_code,finished_at,applied_at)
                VALUES (9811,'CONTENT_GENERATION',1,'COMPLETED',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP),
                       (9812,'CONTENT_GENERATION',1,'COMPLETED',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP),
                       (9813,'INDEXING',1,'PENDING',NULL,NULL)
                """);
        jdbc.update("INSERT INTO tbl_member_material(material_id,member_id,source_id,material_name,quota_locked) VALUES (9814,9101,9811,'자료1',false),(9815,9101,9812,'자료2',true),(9816,9101,9813,'자료3',false)");
        jdbc.update("INSERT INTO tbl_source_locator(locator_id,source_id,line_start,line_end) VALUES (9817,9811,1,3)");
        jdbc.update("INSERT INTO tbl_source_chunk(chunk_id,locator_id,chunk_text) VALUES (9818,9817,'근거 문장')");
        when(client.generate(any())).thenReturn(new ChatMessageResponse("공부 답변", List.of(new Source("9811","9818","9817","1~3줄"))));
        send(DAILY.replace("VILLAGE_NEWS", "STUDY"), key()).andExpect(status().isOk())
                .andExpect(jsonPath("$.sources[0].documentId").value("9814"))
                .andExpect(jsonPath("$.sources[0].chunkId").value("9818"));
        verify(client).generate(argThat(request -> request.documentIds().equals(List.of("9811"))));
        assertThat(count("SELECT count(*) FROM tbl_chat_evidence WHERE locator_id=9817")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM tbl_chat WHERE daughter_id=9201 AND topic_code='STUDY_QUESTION'")).isEqualTo(1);
    }

    private ResultActions send(String body, String key) throws Exception {
        return mvc.perform(post(PATH).header("Authorization", "Bearer " + token)
                .header("Idempotency-Key", key).contentType("application/json").content(body));
    }

    private long count(String query) {
        return jdbc.queryForObject(query, Long.class);
    }

    private String key() {
        return UUID.randomUUID().toString();
    }
}
