package com.parentingbystudy.backend.relationship.repository;

import com.parentingbystudy.backend.relationship.entity.Runaway;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface RunawayRepository extends JpaRepository<Runaway, Long> {

    Optional<Runaway> findByDaughterIdAndReturnedAtIsNull(long daughterId);

    long countByDaughterId(long daughterId);
}
