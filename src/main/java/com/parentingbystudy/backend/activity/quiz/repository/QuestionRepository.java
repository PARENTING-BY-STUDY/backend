package com.parentingbystudy.backend.activity.quiz.repository;

import com.parentingbystudy.backend.activity.quiz.entity.Question;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface QuestionRepository extends JpaRepository<Question, Long> {

    // 원문 근거와 유형별 보기 검증 조건을 충족한 문항을 조회한다.
    @Query(value = """
        SELECT q.*
        FROM tbl_question q
        WHERE q.subtopic_id = :subtopicId
          AND q.question_kind = :questionKind
          AND EXISTS (
              SELECT 1
              FROM tbl_question_evidence e
              WHERE e.question_id = q.question_id
          )
          AND (q.question_kind <> 'MULTIPLE_CHOICE' OR (
              SELECT COUNT(*) = 4
                 AND COUNT(*) FILTER (WHERE o.is_correct) = 1
                 AND COUNT(DISTINCT o.option_text) = 4
              FROM tbl_question_option o
              WHERE o.question_id = q.question_id
          ))
        ORDER BY q.question_id
        """, nativeQuery = true)
    List<Question> findVerifiedQuestions(
            @Param("subtopicId") Long subtopicId,
            @Param("questionKind") String questionKind);
}