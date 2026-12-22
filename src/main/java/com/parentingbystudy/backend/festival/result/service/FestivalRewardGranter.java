package com.parentingbystudy.backend.festival.result.service;

import com.parentingbystudy.backend.festival.core.entity.FestivalStatType;

// 딸 스탯(상한 200)과 회원 금화 잔액에 수확제 보상을 원자적으로 반영하는 경계 포트 (FES-API-006)
public interface FestivalRewardGranter {

    /**
     * 딸의 대응 성장 스탯(상한 200)과 회원의 금화 잔액을 갱신하고, 실제로 증가한 스탯 양을 반환한다.
     */
    int grantReward(Long daughterId, FestivalStatType statType, int statBonus, int goldBonus);
}
