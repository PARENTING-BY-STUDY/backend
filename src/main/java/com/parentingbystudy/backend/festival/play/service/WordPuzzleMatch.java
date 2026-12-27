package com.parentingbystudy.backend.festival.play.service;

import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatch;
import com.parentingbystudy.backend.festival.content.entity.FestivalQuestion;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlay;

import java.util.List;
import java.util.Optional;

// 진행 중인 워드 퍼즐 경기 정보 (FES-API-016, FES-API-005)
public record WordPuzzleMatch(
        // 수확제, 현재 경기
        Festival festival,
        FestivalMatch match,
        // 딸과 상대의 참가자 ID
        long daughterEntrantId,
        long opponentEntrantId,
        // 문제 3개 (번호순), 지금까지의 제출 기록
        List<FestivalQuestion> questions,
        List<FestivalPlay> plays
) {
    // 딸이 아직 답하지 않은 첫 문제
    Optional<FestivalQuestion> currentQuestion() {
        return questions.stream()
                .filter(question -> !isAnswered(question.getFestivalQuestionId()))
                .findFirst();
    }

    private boolean isAnswered(long questionId) {
        return plays.stream().anyMatch(play ->
                play.getEntrantId() == daughterEntrantId && play.getFestivalQuestionId() == questionId);
    }
}
