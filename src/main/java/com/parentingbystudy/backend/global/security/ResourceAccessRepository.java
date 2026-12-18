package com.parentingbystudy.backend.global.security;

import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

@Repository
public class ResourceAccessRepository {

    private final EntityManager entityManager;

    public ResourceAccessRepository(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    public Optional<Long> gameOwner(long gameId) {
        return owner("SELECT member_id FROM tbl_daughter WHERE daughter_id = :id", gameId);
    }

    public Optional<DocumentOwner> documentOwner(long documentId) {
        List<?> rows = entityManager.createNativeQuery("""
                SELECT member_id, removed_at IS NOT NULL AS removed, quota_locked
                FROM tbl_member_material WHERE material_id = :documentId
                """)
                .setParameter("documentId", documentId)
                .getResultList();
        if (rows.isEmpty()) {
            return Optional.empty();
        }

        Object[] row = (Object[]) rows.getFirst();
        return Optional.of(new DocumentOwner(((Number) row[0]).longValue(), (boolean) row[1], (boolean) row[2]));
    }

    public Optional<Long> archivedNoteOwner(long archivedNoteId) {
        return owner("""
                SELECT material.member_id FROM tbl_archived_note note
                JOIN tbl_member_material material ON material.material_id = note.material_id
                WHERE note.archived_note_id = :id
                """, archivedNoteId);
    }

    public Optional<Long> savedCardOwner(long cardId) {
        return owner("SELECT member_id FROM tbl_saved_flashcard WHERE saved_card_id = :id", cardId);
    }

    public boolean subscriptionActive(long memberId, Instant now) {
        return Boolean.TRUE.equals(entityManager.createNativeQuery("""
                SELECT EXISTS(SELECT 1 FROM tbl_subscription_period
                              WHERE member_id = :memberId AND starts_at <= :now AND ends_at > :now)
                """)
                .setParameter("memberId", memberId)
                .setParameter("now", now.atOffset(ZoneOffset.UTC))
                .getSingleResult());
    }

    private Optional<Long> owner(String sql, long id) {
        List<?> rows = entityManager.createNativeQuery(sql)
                .setParameter("id", id)
                .getResultList();
        return rows.isEmpty() ? Optional.empty() : Optional.of(((Number) rows.getFirst()).longValue());
    }

    public record DocumentOwner(long memberId, boolean removed, boolean quotaLocked) {
    }
}
