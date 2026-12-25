package com.parentingbystudy.backend.ending.dto.response;

import java.util.List;

// 확정된 엔딩과 잠긴 유료 엔딩 (END-API-002, REL-API-006)
public record EndingResultResponse(
        Ending ending,
        // 최대 1건. 없을 시 빈 배열
        List<LockedEnding> lockedEndings
) {
    public record Ending(String endingId, String job, String grade) {
    }

    public record LockedEnding(String endingId, String job, String grade, boolean locked) {
    }
}
