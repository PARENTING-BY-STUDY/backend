package com.parentingbystudy.backend.festival.play.service;

import com.parentingbystudy.backend.festival.bracket.entity.BracketRound;

// 라운드별 상대 정답률(8강 45%·4강 60%·결승 78%)에 따른 스피드 빙고 상대 판정 경계 (FES-008)
public interface SpeedBingoOpponentJudge {

    boolean isOpponentCorrect(BracketRound round);
}
