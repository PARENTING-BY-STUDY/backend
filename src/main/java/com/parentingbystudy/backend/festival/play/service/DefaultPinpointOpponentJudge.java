package com.parentingbystudy.backend.festival.play.service;

import com.parentingbystudy.backend.festival.bracket.entity.BracketRound;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.stereotype.Component;

@Component
public class DefaultPinpointOpponentJudge implements PinpointOpponentJudge {

    @Override
    public boolean isOpponentCorrect(BracketRound round) {
        return ThreadLocalRandom.current().nextDouble() < round.getOpponentAccuracyRate();
    }
}
