package com.parentingbystudy.backend;

import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

final class QuizEndingTestData {

    private QuizEndingTestData() {
    }

    // 기존 퀴즈 테스트의 첫 게임을 6년 차 12월로 옮긴다. (END-API-001)
    static void prepare(JdbcTemplate jdbc, int stress) {
        jdbc.update("""
                UPDATE tbl_daughter
                SET current_game_year = 6, current_game_month = 12, stress = ?
                WHERE daughter_id = 4201
                """, stress);
        jdbc.update("""
                UPDATE tbl_month_plan SET game_year = 6, game_month = 12
                WHERE month_plan_id = 4701
                """);
        jdbc.update("""
                UPDATE tbl_emotion_assessment SET game_year = 6, game_month = 12
                WHERE emotion_assessment_id = 4211
                """);
        jdbc.update("""
                UPDATE tbl_action_slot SET initial_stress = ? WHERE slot_id = 4801
                """, stress);

        // 다른 테스트가 같은 ID에 다른 엔딩을 등록한 경우에도 판정 기준을 일정하게 유지한다.
        jdbc.execute("TRUNCATE TABLE tbl_ending_catalog CASCADE");

        // 퀴즈 테스트 단독 실행 시에도 엔딩 판정 기준을 준비한다.
        jdbc.update("""
                INSERT INTO tbl_ending_catalog
                    (ending_id, ending_code, ending_name, grade_code, priority, access_code)
                VALUES (1, 'DEMON_KING', '마왕', 'S', 0, 'PAID'),
                       (2, 'QUEEN', '여왕', 'S', 1, 'PAID'),
                       (3, 'ROYAL_MAGE', '왕궁마법사', 'A', 2, 'PAID'),
                       (4, 'CHANCELLOR', '재상', 'A', 3, 'PAID'),
                       (5, 'JUDGE', '재판관', 'B', 4, 'PAID'),
                       (6, 'KNIGHT', '기사', 'C', 5, 'PAID'),
                       (7, 'WRITER', '작가', 'D', 6, 'FREE'),
                       (8, 'TUTOR', '가정교사', 'D', 7, 'FREE'),
                       (9, 'FARMER', '농부', 'E', 8, 'FREE'),
                       (10, 'UNEMPLOYED', '무직', 'F', 9, 'FREE')
                """);
    }

    static void assertInterrupted(JdbcTemplate jdbc, long currentQuestionId) {
        // 마지막 달에는 스트레스 200을 유지한 채 가출 없이 엔딩을 확정한다.
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM tbl_daughter
                WHERE daughter_id = 4201 AND lifecycle_state = 'ENDED'
                  AND current_game_year = 6 AND current_game_month = 12
                  AND stress = 200
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM tbl_daughter_ending WHERE daughter_id = 4201
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM tbl_runaway WHERE daughter_id = 4201
                """, Integer.class)).isZero();

        // 중단된 행동칸은 미완료로 남기고 부분 보상을 저장하지 않는다. (ACT-007)
        assertThat(jdbc.queryForObject("""
                SELECT status_code FROM tbl_action_slot WHERE slot_id = 4801
                """, String.class)).isEqualTo("IN_PROGRESS");
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM tbl_action_result WHERE slot_id = 4801
                """, Integer.class)).isZero();
        assertThat(jdbc.queryForObject("""
                SELECT stress_delta FROM tbl_slot_question
                WHERE slot_id = 4801 AND slot_question_id = ?
                """, Integer.class, currentQuestionId)).isEqualTo(20);

        // 제출과 이어풀기 모두 엔딩이 확정된 문항 뒤의 문항을 공개하지 않는다.
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM tbl_slot_question
                WHERE slot_id = 4801 AND opened_at IS NOT NULL
                  AND question_no > (
                      SELECT question_no FROM tbl_slot_question WHERE slot_question_id = ?
                  )
                """, Integer.class, currentQuestionId)).isZero();
    }
}
