package com.parentingbystudy.backend.festival.play.service;

import com.parentingbystudy.backend.festival.bracket.entity.BracketRound;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.stereotype.Component;

@Component
public class DefaultSpeedBellOpponentJudge implements SpeedBellOpponentJudge {

    @Override
    public boolean isOpponentMisstrike(BracketRound round) {
        return ThreadLocalRandom.current().nextDouble() < round.getSpeedBellMissRate();
    }
}
