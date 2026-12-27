package com.parentingbystudy.backend.festival.play.service;

import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatch;
import com.parentingbystudy.backend.festival.content.entity.FestivalQuestion;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlay;

import java.util.ArrayList;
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

    // 경기가 끝났는지 확인 (먼저 2문제를 맞혔거나 3문제를 모두 풂)
    boolean isFinished() {
        return hasWinner() || currentQuestion().isEmpty();
    }

    // 딸이 이겼는지 확인 (점수가 같으면 딸 승리)
    boolean daughterWins() {
        return daughterScore() >= opponentScore();
    }

    // 딸의 점수
    int daughterScore() {
        return score(daughterEntrantId);
    }

    // 상대의 점수
    int opponentScore() {
        return score(opponentEntrantId);
    }

    // 방금 저장한 딸과 상대의 기록을 더한 경기 정보 반환
    WordPuzzleMatch withPlays(FestivalPlay daughterPlay, FestivalPlay opponentPlay) {
        List<FestivalPlay> updatedPlays = new ArrayList<>(plays);
        updatedPlays.add(daughterPlay);
        updatedPlays.add(opponentPlay);
        return new WordPuzzleMatch(
                festival, match, daughterEntrantId, opponentEntrantId, questions, updatedPlays);
    }

    // 참가자의 정답 수
    private long countCorrect(long entrantId) {
        return plays.stream()
                .filter(play -> play.getEntrantId() == entrantId)
                .filter(play -> play.isCorrectAnswer())
                .count();
    }

    // 딸이 답한 문제인지 확인
    boolean isAnswered(long questionId) {
        return plays.stream().anyMatch(play ->
                play.getEntrantId() == daughterEntrantId && play.getFestivalQuestionId() == questionId);
    }

    // 참가자의 점수 합계 (정답 +1, 오답 -1)
    private int score(long entrantId) {
        return plays.stream()
                .filter(play -> play.getEntrantId() == entrantId)
                .mapToInt(play -> play.getScoreDelta())
                .sum();
    }
}
