package com.parentingbystudy.backend.festival.content.repository;

import com.parentingbystudy.backend.festival.content.entity.FestivalQuestion;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FestivalQuestionRepository extends JpaRepository<FestivalQuestion, Long> {

    List<FestivalQuestion> findByMatchIdOrderByQuestionNoAsc(Long matchId);

    // 동시 최초 조회에서도 먼저 기록된 공개 시각을 덮어쓰지 않도록 조건부 UPDATE를 사용한다. (FES-002)
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE FestivalQuestion q
               SET q.openedAt = :openedAt
             WHERE q.festivalQuestionId = :questionId
               AND q.openedAt IS NULL
            """)
    int markOpenedIfAbsent(
            @Param("questionId") Long questionId,
            @Param("openedAt") OffsetDateTime openedAt
    );
}
