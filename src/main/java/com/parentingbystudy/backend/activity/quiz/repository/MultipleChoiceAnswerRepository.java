package com.parentingbystudy.backend.activity.quiz.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class MultipleChoiceAnswerRepository {

    private final JdbcClient jdbcClient;

    // 출제 문항을 순번대로 잠가 동시 답안 제출 및 진행 순서의 변경을 제어한다. (ACT-API-004)
    public List<IssuedQuestion> findQuestionsForUpdate(long slotId) {
        return jdbcClient.sql("""
                SELECT slot_question_id,
                       question_no,
                       prompt_at_issue,
                       opened_at IS NOT NULL AS opened,
                       answer_state
                FROM tbl_slot_question
                WHERE slot_id = :slotId
                ORDER BY question_no
                FOR UPDATE
                """)
                .param("slotId", slotId)
                .query((rs, rowNum) -> new IssuedQuestion(
                        rs.getLong("slot_question_id"),
                        rs.getShort("question_no"),
                        rs.getString("prompt_at_issue"),
                        rs.getBoolean("opened"),
                        rs.getString("answer_state")
                ))
                .list();
    }

    // 해당 출제 문항에 속한 보기의 출제 당시 정답 여부를 조회한다. (ACT-API-004)
    public Optional<Boolean> findChoiceCorrectness(
            long questionId, long choiceId) {

        return jdbcClient.sql("""
                SELECT correct_at_issue
                FROM tbl_slot_option
                WHERE slot_question_id = :questionId
                  AND slot_option_id = :choiceId
                """)
                .param("questionId", questionId)
                .param("choiceId", choiceId)
                .query(Boolean.class)
                .optional();
    }

    // 다음 문항의 보기는 출제 당시 저장된 표시 순서대로 조회한다. (ACT-API-004)
    public List<IssuedChoice> findChoices(long questionId) {
        return jdbcClient.sql("""
                SELECT slot_option_id,
                       option_text_at_issue
                FROM tbl_slot_option
                WHERE slot_question_id = :questionId
                ORDER BY display_no
                """)
                .param("questionId", questionId)
                .query((rs, rowNum) -> new IssuedChoice(
                        rs.getLong("slot_option_id"),
                        rs.getString("option_text_at_issue")
                ))
                .list();
    }

    // 출제 건당 답안 결과는 한 번만 저장하며 실제 반영된 스트레스 변화량을 기록한다. (ACT-API-004)
    public int saveAnswer(
            long slotId, long questionId, long choiceId,
            boolean correct, int stressDelta, Instant answeredAt) {

        return jdbcClient.sql("""
                UPDATE tbl_slot_question
                SET selected_slot_option_id = :choiceId,
                    answer_state = 'SUBMITTED',
                    is_correct = :correct,
                    stress_delta = :stressDelta,
                    answered_at = :answeredAt
                WHERE slot_id = :slotId
                  AND slot_question_id = :questionId
                  AND answer_state IS NULL
                  AND opened_at IS NOT NULL
                """)
                .param("slotId", slotId)
                .param("questionId", questionId)
                .param("choiceId", choiceId)
                .param("correct", correct)
                .param("stressDelta", stressDelta)
                .param("answeredAt", answeredAt.atOffset(ZoneOffset.UTC))
                .update();
    }

    // 다음 문항을 처음 열 때 개시 시각을 기록하고 기존 개시 시각은 유지한다. (ACT-API-002, ACT-API-004)
    public int openQuestion(
            long slotId, long questionId, Instant openedAt) {

        return jdbcClient.sql("""
                UPDATE tbl_slot_question
                SET opened_at = COALESCE(opened_at, :openedAt)
                WHERE slot_id = :slotId
                  AND slot_question_id = :questionId
                  AND answer_state IS NULL
                """)
                .param("slotId", slotId)
                .param("questionId", questionId)
                .param("openedAt", openedAt.atOffset(ZoneOffset.UTC))
                .update();
    }

    public record IssuedQuestion(
            long questionId,
            short questionNo,
            String prompt,
            boolean opened,
            String answerState
    ) {
    }

    public record IssuedChoice(
            long choiceId,
            String text
    ) {
    }
}