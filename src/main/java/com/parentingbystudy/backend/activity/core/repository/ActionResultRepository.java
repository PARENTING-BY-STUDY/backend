package com.parentingbystudy.backend.activity.core.repository;

import com.parentingbystudy.backend.activity.core.entity.ActionResult;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ActionResultRepository
        extends JpaRepository<ActionResult, Long> {
}
