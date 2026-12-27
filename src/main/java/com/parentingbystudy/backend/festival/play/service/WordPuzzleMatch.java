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
    // 먼저 맞히면 이기는 정답 수
    private static final int CORRECT_TO_WIN = 2;

    // 딸이 아직 답하지 않은 첫 문제
    Optional<FestivalQuestion> currentQuestion() {
        return questions.stream()
                .filter(question -> !isAnswered(question.getFestivalQuestionId()))
                .findFirst();
    }

    // 딸이나 상대가 먼저 2문제를 맞혔는지 확인
    boolean hasWinner() {
        return countCorrect(daughterEntrantId) >= CORRECT_TO_WIN
                || countCorrect(opponentEntrantId) >= CORRECT_TO_WIN;
    }

    // 참가자의 정답 수
    private long countCorrect(long entrantId) {
        return plays.stream()
                .filter(play -> play.getEntrantId() == entrantId)
                .filter(play -> play.isCorrectAnswer())
                .count();
    }

    // 딸이 답한 문제인지 확인
    private boolean isAnswered(long questionId) {
        return plays.stream().anyMatch(play ->
                play.getEntrantId() == daughterEntrantId && play.getFestivalQuestionId() == questionId);
    }
}
