package com.parentingbystudy.backend.festival.play.service;

import com.parentingbystudy.backend.festival.content.entity.FestivalPartKind;
import com.parentingbystudy.backend.festival.content.entity.FestivalQuestion;
import com.parentingbystudy.backend.festival.content.repository.FestivalPartRepository;
import com.parentingbystudy.backend.festival.play.dto.response.WordPuzzleResponse;
import com.parentingbystudy.backend.festival.play.dto.response.WordPuzzleResponse.Chip;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

// 워드 퍼즐 문제 조회 (FES-API-016)
@Service
@RequiredArgsConstructor
public class WordPuzzleQueryService {

    // 한 문제의 빈칸 수
    private static final int BLANK_COUNT = 2;

    // 딸 접근 권한, 경기 조회, 단어 칩 조회
    private final ResourceAccessService resourceAccessService;
    private final WordPuzzleMatchReader matchReader;
    private final FestivalPartRepository partRepository;

    // 딸이 아직 답하지 않은 첫 문제 조회
    @Transactional(readOnly = true)
    public WordPuzzleResponse getPuzzle(long memberId, long gameId, int year, long matchId) {
        // 1. 로그인한 회원의 딸인지 확인
        resourceAccessService.requireGame(memberId, gameId);
        // 2. 종목, 경기 상태, 문제 생성 여부 확인
        WordPuzzleMatch match = matchReader.read(gameId, year, matchId);
        // 3. 조회 중 승패가 정해진 경기인지 확인
        if (match.hasWinner()) {
            throw new BusinessException(ErrorCode.MATCH_ALREADY_FINISHED);
        }
        // 4. 현재 문제 반환 (세 문제 모두 답했으면 끝난 경기)
        return match.currentQuestion()
                .map(question -> toResponse(question))
                .orElseThrow(() -> new BusinessException(ErrorCode.MATCH_ALREADY_FINISHED));
    }

    // 문제와 단어 칩을 응답으로 변환 (정답은 보내지 않음)
    private WordPuzzleResponse toResponse(FestivalQuestion question) {
        long questionId = question.getFestivalQuestionId();
        return new WordPuzzleResponse(
                String.valueOf(questionId), question.getPrompt(), findChips(questionId));
    }

    // 빈칸에 놓을 단어 칩 조회 (번호순)
    private List<Chip> findChips(long questionId) {
        List<Chip> chips = partRepository
                .findByFestivalQuestionIdOrderByPartKindAscPartNoAsc(questionId).stream()
                .filter(part -> part.getPartKind() == FestivalPartKind.WORD_CHIP)
                .map(part -> new Chip(String.valueOf(part.getPartId()), part.getDisplayText()))
                .toList();
        // 칩이 빈칸 수보다 적으면 풀 수 없는 문제이므로 오류 처리
        if (chips.size() < BLANK_COUNT) {
            throw new IllegalStateException("워드 퍼즐 단어 칩 부족: questionId=" + questionId);
        }
        return chips;
    }
}
