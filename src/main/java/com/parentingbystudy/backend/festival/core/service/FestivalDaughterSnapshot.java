package com.parentingbystudy.backend.festival.core.service;

// 타 도메인(daughter) 엔티티를 직접 참조하지 않기 위한 읽기 전용 스냅샷
public record FestivalDaughterSnapshot(
        Long daughterId,
        Long memberId,
        String daughterName,
        int currentGameYear,
        int currentGameMonth,
        boolean runaway
) {
}
