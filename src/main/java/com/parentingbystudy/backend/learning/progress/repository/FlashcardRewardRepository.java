package com.parentingbystudy.backend.learning.progress.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class FlashcardRewardRepository {

    private final JdbcClient jdbcClient;

    // 회원의 과목 진도와 소주제에 플래시카드 보상을 지급했다고 표시한다.
    // 미지급에서 지급으로 바뀐 경우에만 1행이 갱신되어 같은 소주제의 중복 지급을 막는다. (ERD 28)
    public int markGranted(long progressId, long subtopicId) {
        return jdbcClient.sql("""
                UPDATE tbl_chapter_unlock SET flashcard_reward_granted = TRUE
                WHERE progress_id = :progressId AND subtopic_id = :subtopicId AND NOT flashcard_reward_granted
                """)
                .param("progressId", progressId)
                .param("subtopicId", subtopicId)
                .update();
    }
}
