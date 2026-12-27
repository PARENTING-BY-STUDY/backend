package com.parentingbystudy.backend.festival.play.service;

import com.parentingbystudy.backend.festival.bracket.entity.BracketRound;
import org.springframework.stereotype.Component;

import java.util.concurrent.ThreadLocalRandom;

// 워드 퍼즐 NPC 정답 확률 적용 (FES-API-005)
@Component
public class WordPuzzleOpponentJudge {

    // 라운드별 확률로 NPC가 맞혔는지 판정 (8강 → 4강 → 결승 순으로 상승)
    public boolean isCorrect(BracketRound round) {
        return ThreadLocalRandom.current().nextDouble() < round.getOpponentAccuracyRate();
    }
}