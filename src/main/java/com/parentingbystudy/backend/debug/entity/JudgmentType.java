package com.parentingbystudy.backend.debug.entity;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

// 디버그 판정 종류 (DBG-API-003)
@Getter
@RequiredArgsConstructor
public enum JudgmentType {

    // 가출 실행
    RUNAWAY("RUNAWAY_JUDGE"),
    // 엔딩 확정
    ENDING("ENDING_JUDGE");

    // 디버그 조작 이력에 남길 이름
    private final String fieldCode;
}