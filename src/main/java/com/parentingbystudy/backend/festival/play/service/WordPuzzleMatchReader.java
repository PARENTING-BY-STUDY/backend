package com.parentingbystudy.backend.festival.play.service;

import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatch;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatchState;
import com.parentingbystudy.backend.festival.bracket.repository.FestivalEntrantRepository;
import com.parentingbystudy.backend.festival.bracket.repository.FestivalMatchRepository;
import com.parentingbystudy.backend.festival.bracket.repository.FestivalMatchSideRepository;
import com.parentingbystudy.backend.festival.content.entity.FestivalQuestion;
import com.parentingbystudy.backend.festival.content.repository.FestivalQuestionRepository;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlay;
import com.parentingbystudy.backend.festival.play.repository.FestivalPlayRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

// 워드 퍼즐 경기 조회 및 진행 가능 여부 확인 (FES-API-016, FES-API-005)
@Component
@RequiredArgsConstructor
class WordPuzzleMatchReader {

    // 한 경기의 문제 수
    private static final int QUESTION_COUNT = 3;

    // 수확제, 경기와 참가자
    private final FestivalRepository festivalRepository;
    private final FestivalMatchRepository matchRepository;
    private final FestivalMatchSideRepository sideRepository;
    private final FestivalEntrantRepository entrantRepository;

    // 문제, 제출 기록
    private final FestivalQuestionRepository questionRepository;
    private final FestivalPlayRepository playRepository;

    // 경기 조회 → 진행 가능 여부 확인 → 문제와 제출 기록 조회
    WordPuzzleMatch read(long gameId, int year, long matchId) {
        Festival festival = findFestival(gameId, year);
        FestivalMatch match = findMatch(festival.getFestivalId(), matchId);
        long daughterEntrantId = findDaughterEntrantId(festival.getFestivalId());
        List<Long> entrantIds = findEntrantIds(matchId);
        requirePlayable(match, entrantIds.contains(daughterEntrantId));
        requireContentReady(festival.getContentState());

        long opponentEntrantId = entrantIds.stream()
                .filter(id -> id != daughterEntrantId)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("상대 참가자 없음: matchId=" + matchId));
        List<FestivalQuestion> questions = findQuestions(matchId);
        return new WordPuzzleMatch(festival, match, daughterEntrantId, opponentEntrantId,
                questions, findPlays(questions));
    }

    // 제출할 경기를 잠근 후 조회 (동시 제출 시 중복 채점 방지)
    WordPuzzleMatch readForUpdate(long gameId, int year, long matchId) {
        matchRepository.findByIdForUpdate(matchId);
        return read(gameId, year, matchId);
    }

    // 워드 퍼즐을 선택한 수확제 조회
    private Festival findFestival(long gameId, int year) {
        return festivalRepository.findByDaughterIdAndGameYear(gameId, year)
                .filter(festival -> festival.getEventKind() == FestivalEventKind.WORD_PUZZLE)
                .orElseThrow(() -> new BusinessException(ErrorCode.FESTIVAL_EVENT_NOT_SELECTED));
    }

    // 경기 조회 (다른 수확제의 경기는 없는 경기로 처리)
    private FestivalMatch findMatch(long festivalId, long matchId) {
        return matchRepository.findById(matchId)
                .filter(match -> match.getFestivalId() == festivalId)
                .orElseThrow(() -> new BusinessException(ErrorCode.MATCH_NOT_FOUND));
    }

    // 딸의 참가자 ID 조회
    private long findDaughterEntrantId(long festivalId) {
        return entrantRepository.findByFestivalIdOrderBySeedNoAsc(festivalId).stream()
                .filter(entrant -> entrant.isDaughter())
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("딸 참가자 없음: festivalId=" + festivalId))
                .getEntrantId();
    }

    // 경기에 참가하는 두 명의 ID 조회
    private List<Long> findEntrantIds(long matchId) {
        return sideRepository.findByMatchIdOrderBySideNoAsc(matchId).stream()
                .map(side -> side.getEntrantId())
                .toList();
    }

    // 문제 3개 조회 (번호순)
    private List<FestivalQuestion> findQuestions(long matchId) {
        List<FestivalQuestion> questions = questionRepository.findByMatchIdOrderByQuestionNoAsc(matchId);
        if (questions.size() != QUESTION_COUNT) {
            throw new IllegalStateException("워드 퍼즐 문제 수 오류: matchId=" + matchId);
        }
        return questions;
    }

    // 딸과 상대의 제출 기록 조회
    private List<FestivalPlay> findPlays(List<FestivalQuestion> questions) {
        List<Long> questionIds = questions.stream()
                .map(question -> question.getFestivalQuestionId())
                .toList();
        return playRepository.findByFestivalQuestionIdIn(questionIds);
    }

    // 딸이 참가하고 아직 끝나지 않은 경기만 진행 가능
    private static void requirePlayable(FestivalMatch match, boolean daughterInMatch) {
        // 다음 라운드 경기는 딸이 이겨야 생기므로 라운드 순서는 확인하지 않는다.
        if (!daughterInMatch) {
            throw new BusinessException(ErrorCode.MATCH_NOT_PLAYABLE);
        }
        if (match.getMatchState() != FestivalMatchState.IN_PROGRESS) {
            throw new BusinessException(ErrorCode.MATCH_ALREADY_FINISHED);
        }
    }

    // 문제 생성이 끝난 수확제만 진행 가능
    private static void requireContentReady(FestivalContentState state) {
        // 자동 재시도까지 실패한 상태로 화면에서 다시 생성하기를 안내한다.
        if (state == FestivalContentState.FAILED) {
            throw new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE);
        }
        if (state != FestivalContentState.COMPLETED) {
            throw new BusinessException(ErrorCode.FESTIVAL_CONTENT_NOT_READY);
        }
    }
}