package com.parentingbystudy.backend.festival.result.service;

import com.parentingbystudy.backend.festival.core.dto.response.FestivalResultResponse;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.result.entity.FestivalPlace;

// 수확제 등급·보상 반영(FES-API-006) 구현 전후로 결과 확정과 11월 전환을 연결하는 경계 포트
public interface FestivalResultFinalizer {

    FestivalResultResponse finalizeFestivalResult(
            Long festivalId,
            Long daughterId,
            int year,
            FestivalEventKind eventKind,
            FestivalPlace finalPlace
    );
}
