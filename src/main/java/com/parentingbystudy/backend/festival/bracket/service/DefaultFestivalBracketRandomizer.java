package com.parentingbystudy.backend.festival.bracket.service;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import org.springframework.stereotype.Component;

@Component
public class DefaultFestivalBracketRandomizer implements FestivalBracketRandomizer {

    private final Random random = new SecureRandom();

    @Override
    public <T> List<T> shuffle(List<T> items) {
        List<T> copy = new ArrayList<>(items);
        Collections.shuffle(copy, random);
        return copy;
    }

    @Override
    public boolean firstSideWins() {
        return random.nextBoolean();
    }
}
