package com.parentingbystudy.backend.debug.dto.response;

import com.parentingbystudy.backend.daughter.core.service.DaughterService.DaughterStats;

import java.util.List;

public record DebugStatInjectResponse(List<Stat> stats, int stress, int affection) {

    public static DebugStatInjectResponse from(DaughterStats stats) {
        return new DebugStatInjectResponse(
                List.of(new Stat("knowledge", stats.knowledge()), new Stat("logic", stats.logic()),
                        new Stat("agility", stats.agility()), new Stat("sensitivity", stats.sensitivity())),
                stats.stress(), stats.affection());
    }

    public record Stat(String code, int value) {
    }
}
