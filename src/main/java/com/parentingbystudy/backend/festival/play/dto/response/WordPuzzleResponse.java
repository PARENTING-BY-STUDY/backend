package com.parentingbystudy.backend.festival.play.dto.response;

import java.util.List;

// 워드 퍼즐 문제 조회 응답 (정답 제외, FES-API-016)
public record WordPuzzleResponse(
        // 문제 ID, 빈칸 2개가 있는 문장
        String puzzleId,
        String template,
        // 빈칸에 놓을 단어 칩
        List<Chip> chips
) {
    // 칩 ID와 단어
    public record Chip(String chipId, String text) {
    }
}