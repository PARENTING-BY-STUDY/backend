package com.parentingbystudy.backend.activity.quiz.repository;

import com.parentingbystudy.backend.activity.quiz.entity.QuestionOption;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface QuestionOptionRepository extends JpaRepository<QuestionOption, Long> {

    List<QuestionOption> findByQuestionIdOrderByOptionNoAsc(Long questionId);
}