package com.parentingbystudy.backend.festival.core.service;

import java.util.Optional;

// daughter 도메인 구현(CHR-API-002) 머지 후 해당 도메인 service로 연결하는 경계 포트
public interface FestivalDaughterReader {

    Optional<FestivalDaughterSnapshot> findById(Long daughterId);
}
