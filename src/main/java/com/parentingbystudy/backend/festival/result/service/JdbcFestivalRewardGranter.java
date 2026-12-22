package com.parentingbystudy.backend.festival.result.service;

import com.parentingbystudy.backend.festival.core.entity.FestivalStatType;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

// daughter·member 도메인 보상 서비스 연동 전, 동일 트랜잭션으로 스탯(상한 200)·금화를 반영하는 구현체 (FES-API-006)
@Component
@RequiredArgsConstructor
public class JdbcFestivalRewardGranter implements FestivalRewardGranter {

    public static final int MAX_GROWTH_STAT = 200;

    private static final String SELECT_DAUGHTER_FOR_UPDATE_SQL = """
            SELECT member_id, knowledge, logic, agility, sensitivity
            FROM tbl_daughter
            WHERE daughter_id = :daughterId
            FOR UPDATE
            """;

    private static final String UPDATE_KNOWLEDGE_SQL =
            "UPDATE tbl_daughter SET knowledge = :nextStat WHERE daughter_id = :daughterId";
    private static final String UPDATE_LOGIC_SQL =
            "UPDATE tbl_daughter SET logic = :nextStat WHERE daughter_id = :daughterId";
    private static final String UPDATE_AGILITY_SQL =
            "UPDATE tbl_daughter SET agility = :nextStat WHERE daughter_id = :daughterId";
    private static final String UPDATE_SENSITIVITY_SQL =
            "UPDATE tbl_daughter SET sensitivity = :nextStat WHERE daughter_id = :daughterId";

    private static final String UPDATE_MEMBER_GOLD_SQL = """
            UPDATE tbl_member
            SET gold_balance = gold_balance + :goldBonus
            WHERE member_id = :memberId
            """;

    private final JdbcClient jdbcClient;

    @Override
    public int grantReward(Long daughterId, FestivalStatType statType, int statBonus, int goldBonus) {
        if (daughterId == null || statType == null || statBonus < 0 || goldBonus < 0) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }

        DaughterStatsRow row = jdbcClient.sql(SELECT_DAUGHTER_FOR_UPDATE_SQL)
                .param("daughterId", daughterId)
                .query((rs, rowNum) -> new DaughterStatsRow(
                        rs.getLong("member_id"),
                        rs.getInt("knowledge"),
                        rs.getInt("logic"),
                        rs.getInt("agility"),
                        rs.getInt("sensitivity")
                ))
                .optional()
                .orElseThrow(() -> new BusinessException(ErrorCode.GAME_NOT_FOUND));

        int currentStat = row.statOf(statType);
        // 성장 스탯 상한 200을 적용해 실제로 오른 값만 기록한다. (FES-006)
        int nextStat = Math.min(MAX_GROWTH_STAT, currentStat + statBonus);
        int actualStatDelta = Math.max(0, nextStat - currentStat);

        if (actualStatDelta > 0) {
            int updatedDaughter = jdbcClient.sql(updateStatSql(statType))
                    .param("nextStat", nextStat)
                    .param("daughterId", daughterId)
                    .update();
            if (updatedDaughter != 1) {
                throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
            }
        }

        // 스탯이 상한 때문에 덜 올라도 금화는 기준 금액을 그대로 지급한다. (FES-006)
        if (goldBonus > 0) {
            int updatedMember = jdbcClient.sql(UPDATE_MEMBER_GOLD_SQL)
                    .param("goldBonus", goldBonus)
                    .param("memberId", row.memberId())
                    .update();
            if (updatedMember != 1) {
                throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
            }
        }

        return actualStatDelta;
    }

    private String updateStatSql(FestivalStatType statType) {
        return switch (statType) {
            case KNOWLEDGE -> UPDATE_KNOWLEDGE_SQL;
            case LOGIC -> UPDATE_LOGIC_SQL;
            case AGILITY -> UPDATE_AGILITY_SQL;
            case SENSITIVITY -> UPDATE_SENSITIVITY_SQL;
        };
    }

    private record DaughterStatsRow(long memberId, int knowledge, int logic, int agility, int sensitivity) {

        int statOf(FestivalStatType statType) {
            return switch (statType) {
                case KNOWLEDGE -> knowledge;
                case LOGIC -> logic;
                case AGILITY -> agility;
                case SENSITIVITY -> sensitivity;
            };
        }
    }
}
