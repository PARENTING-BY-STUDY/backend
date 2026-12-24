package com.parentingbystudy.backend.ending.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class EndingJudgmentRepository {

    private final JdbcClient jdbcClient;

    // 직업별 엔딩 정의를 판정 우선순위 순으로 조회한다. (END-API-001)
    public List<EndingCatalogEntry> findCatalog() {
        return jdbcClient.sql("""
                        SELECT ending_id, ending_code, ending_name, grade_code, priority, access_code
                        FROM tbl_ending_catalog
                        ORDER BY priority ASC
                        """)
                .query((rs, rowNum) -> new EndingCatalogEntry(
                        rs.getInt("ending_id"),
                        rs.getString("ending_code"),
                        rs.getString("ending_name"),
                        rs.getString("grade_code"),
                        rs.getInt("priority"),
                        rs.getString("access_code")))
                .list();
    }

    // 이미 판정한 딸은 최초 저장 결과를 사용한다. (END-API-001)
    public Optional<EndingResult> findByDaughterId(long daughterId) {
        return jdbcClient.sql("""
                        SELECT daughter_id, granted_ending_id, locked_ending_id,
                               subscription_at_judgment, judged_at
                        FROM tbl_daughter_ending
                        WHERE daughter_id = :daughterId
                        """)
                .param("daughterId", daughterId)
                .query((rs, rowNum) -> new EndingResult(
                        rs.getLong("daughter_id"),
                        rs.getInt("granted_ending_id"),
                        rs.getObject("locked_ending_id", Integer.class),
                        rs.getString("subscription_at_judgment"),
                        rs.getObject("judged_at", OffsetDateTime.class).toInstant()))
                .optional();
    }

    // 최초 판정만 삽입한다. 딸 상태와 함께 저장하는 트랜잭션은 호출 서비스가 관리한다.
    public void insert(EndingResult result) {
        jdbcClient.sql("""
                        INSERT INTO tbl_daughter_ending (
                            daughter_id, granted_ending_id, locked_ending_id,
                            subscription_at_judgment, judged_at
                        )
                        VALUES (
                            :daughterId, :grantedEndingId, :lockedEndingId,
                            :subscriptionAtJudgment, :judgedAt
                        )
                        """)
                .param("daughterId", result.daughterId())
                .param("grantedEndingId", result.grantedEndingId())
                .param("lockedEndingId", result.lockedEndingId(), Types.INTEGER)
                .param("subscriptionAtJudgment", result.subscriptionAtJudgment())
                .param("judgedAt", result.judgedAt().atOffset(ZoneOffset.UTC))
                .update();
    }

    // 직업별 엔딩 정의(이름, 등급, 판정 순위, 지급 구분)를 담는다.
    public record EndingCatalogEntry(
            int endingId,        // 엔딩 번호
            String endingCode,  // 직업 코드
            String endingName,  // 화면에 표시할 직업명
            String gradeCode,   // 엔딩 등급 (S~F)
            int priority,       // 판정 순위 (낮을수록 우선)
            String accessCode   // 엔딩 지급 구분 (FREE/PAID)
    ) {
    }

    // 딸에게 최초로 확정된 엔딩 결과와 판정 당시 구독 상태.
    public record EndingResult(
            long daughterId,                // 판정 대상 딸 번호
            int grantedEndingId,            // 지급 엔딩 번호
            Integer lockedEndingId,         // 잠금 엔딩 번호 (없으면 null)
            String subscriptionAtJudgment,  // 판정 당시 회원 구독 상태
            Instant judgedAt                // 엔딩 확정 시각
    ) {
    }
}
