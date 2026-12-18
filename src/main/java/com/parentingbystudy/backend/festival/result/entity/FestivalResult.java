package com.parentingbystudy.backend.festival.result.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

// 결과 확정과 보상 지급을 분리 보관 (FES-006)
@Entity
@Table(name = "tbl_festival_result")
@Getter
@Builder(toBuilder = true)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class FestivalResult {

    @Id
    @Column(name = "festival_id", nullable = false)
    private Long festivalId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "rank_rule_id", nullable = false)
    private FestivalRankRule rankRule;

    @Column(name = "finalized_at", nullable = false)
    private OffsetDateTime finalizedAt;

    @Column(name = "granted_gold")
    private Integer grantedGold;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "granted_stat_delta", columnDefinition = "smallint")
    private Integer grantedStatDelta;

    @Column(name = "rewarded_at")
    private OffsetDateTime rewardedAt;

    public int resolveStatBonus() {
        return grantedStatDelta != null ? grantedStatDelta : rankRule.getStatBonus();
    }

    public int resolveGold() {
        return grantedGold != null ? grantedGold : rankRule.getGoldBonus();
    }
}
