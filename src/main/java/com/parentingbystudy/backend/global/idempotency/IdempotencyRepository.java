package com.parentingbystudy.backend.global.idempotency;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class IdempotencyRepository {

    private final EntityManager entityManager;

    public IdempotencyRepository(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    public boolean tryLock(long memberId, UUID key) {
        // 세션 간 같은 키의 동시 요청도 대기 없이 409로 응답하도록 트랜잭션 단위 잠금을 사용한다.
        return Boolean.TRUE.equals(entityManager.createNativeQuery(
                        "SELECT pg_try_advisory_xact_lock(hashtextextended(:lockKey, 0))")
                .setParameter("lockKey", "idempotency:" + memberId + ":" + key)
                .getSingleResult());
    }

    public Optional<String> find(long memberId, UUID key) {
        List<?> rows = entityManager.createNativeQuery("""
                SELECT idempotency_records ->> :key FROM tbl_member WHERE member_id = :memberId
                """)
                .setParameter("key", key.toString())
                .setParameter("memberId", memberId)
                .getResultList();
        if (rows.isEmpty()) {
            throw new BusinessException(ErrorCode.AUTH_TOKEN_INVALID);
        }
        return Optional.ofNullable((String) rows.getFirst());
    }

    public void save(long memberId, UUID key, String record) {
        int updated = entityManager.createNativeQuery("""
                UPDATE tbl_member
                SET idempotency_records = jsonb_set(idempotency_records, ARRAY[CAST(:key AS text)], CAST(:record AS jsonb), true)
                WHERE member_id = :memberId
                """)
                .setParameter("key", key.toString())
                .setParameter("record", record)
                .setParameter("memberId", memberId)
                .executeUpdate();
        if (updated != 1) {
            throw new BusinessException(ErrorCode.AUTH_TOKEN_INVALID);
        }
    }
}
