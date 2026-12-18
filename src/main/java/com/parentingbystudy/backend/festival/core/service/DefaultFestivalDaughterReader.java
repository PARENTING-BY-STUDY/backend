package com.parentingbystudy.backend.festival.core.service;

import java.util.Optional;
import org.springframework.stereotype.Component;

// daughter 도메인 머지 전 컨텍스트 기동을 위한 기본 구현체
@Component
public class DefaultFestivalDaughterReader implements FestivalDaughterReader {

    @Override
    public Optional<FestivalDaughterSnapshot> findById(Long daughterId) {
        return Optional.empty();
    }
}
