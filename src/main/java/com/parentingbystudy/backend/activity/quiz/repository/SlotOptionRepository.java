package com.parentingbystudy.backend.activity.quiz.repository;

import com.parentingbystudy.backend.activity.quiz.entity.SlotOption;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SlotOptionRepository extends JpaRepository<SlotOption, Long> {

    List<SlotOption> findBySlotQuestionIdOrderByDisplayNoAsc(Long slotQuestionId);
}