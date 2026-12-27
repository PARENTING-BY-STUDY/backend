package com.parentingbystudy.backend.festival.play.dto.response;

import com.parentingbystudy.backend.festival.core.dto.response.FestivalResultResponse;

// 워드 퍼즐 답안 제출 응답 (FES-API-005)
public record WordPuzzleSubmitResponse(
        // 답안 접수 여부 (항상 true)
        boolean accepted,
        // 정답 여부
        boolean correct,
        // 현재 경기의 점수와 승자
        Match match,
        // 다음 라운드 경기 (경기 진행 중이거나 수확제 종료 시 null)
        NextMatch nextMatch,
        // 최종 순위와 보상 (수확제 종료 시에만)
        FestivalResultResponse result
) {
    // 경기 정보 (winner는 DAUGHTER 또는 OPPONENT, 진행 중이면 null)
    public record Match(String matchId, String round, String winner, Score score) {
    }

    // 딸 점수(wins)와 상대 점수(losses), 정답 +1·오답 -1이라 음수 가능
    public record Score(int wins, int losses) {
    }

    // 다음 라운드의 경기
    public record NextMatch(String matchId, String round) {
    }
}
