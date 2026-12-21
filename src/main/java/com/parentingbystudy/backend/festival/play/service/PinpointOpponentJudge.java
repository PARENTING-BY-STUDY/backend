package com.parentingbystudy.backend.festival.play.service;

import com.parentingbystudy.backend.festival.bracket.entity.BracketRound;

public interface PinpointOpponentJudge {

    boolean isOpponentCorrect(BracketRound round);
}
