package com.parentingbystudy.backend.festival.play.service;

import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatchState;
import com.parentingbystudy.backend.festival.bracket.service.FestivalBracket;
import com.parentingbystudy.backend.festival.bracket.service.FestivalBracketService;
import com.parentingbystudy.backend.festival.content.entity.FestivalAnswerRole;
import com.parentingbystudy.backend.festival.content.entity.FestivalPartKind;
import com.parentingbystudy.backend.festival.content.repository.FestivalPartRepository;
import com.parentingbystudy.backend.festival.content.repository.FestivalSolutionRepository;
import com.parentingbystudy.backend.festival.core.dto.response.FestivalResultResponse;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.play.dto.request.WordPuzzleSubmitRequest;
import com.parentingbystudy.backend.festival.play.dto.request.WordPuzzleSubmitRequest.Placement;
import com.parentingbystudy.backend.festival.play.dto.response.WordPuzzleSubmitResponse;
import com.parentingbystudy.backend.festival.play.dto.response.WordPuzzleSubmitResponse.Match;
import com.parentingbystudy.backend.festival.play.dto.response.WordPuzzleSubmitResponse.NextMatch;
import com.parentingbystudy.backend.festival.play.dto.response.WordPuzzleSubmitResponse.Score;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlay;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlayActionKind;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlayChoice;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlayChoiceRole;
import com.parentingbystudy.backend.festival.play.repository.FestivalPlayChoiceRepository;
import com.parentingbystudy.backend.festival.play.repository.FestivalPlayRepository;
import com.parentingbystudy.backend.festival.result.service.FestivalResultFinalizer;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.ErrorResponse;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

// 워드 퍼즐 답안 제출 (FES-API-005)
@Service
@RequiredArgsConstructor
public class WordPuzzleSubmissionService {

    // 같은 요청 확인, 딸 접근 권한 확인
    private final IdempotencyService idempotencyService;
    private final ResourceAccessService resourceAccessService;

    // 경기 조회, NPC 정답 확률 적용
    private final WordPuzzleMatchReader matchReader;
    private final WordPuzzleOpponentJudge opponentJudge;

    // 단어 칩, 정답 조회
    private final FestivalPartRepository partRepository;
    private final FestivalSolutionRepository solutionRepository;

    // 제출 기록과 놓은 칩 저장, 제출 시각
    private final FestivalPlayRepository playRepository;
    private final FestivalPlayChoiceRepository choiceRepository;
    private final Clock clock;

    // 경기 결과, 수확제 최종 결과 확정
    private final FestivalBracketService bracketService;
    private final FestivalResultFinalizer resultFinalizer;

    // 답안 제출 (같은 요청 재전송 시 처음 응답 반환)
    @Transactional
    public IdempotencyResult<JsonNode> submit(long memberId, String key, long gameId, int year, long matchId,
                                              WordPuzzleSubmitRequest request) {
        // 1. 빈칸 1, 2에 서로 다른 칩을 놓았는지 확인
        List<String> chipIds = requireChipIds(request.placements());
        // 2. 재전송 여부를 비교할 요청 주소와 답안 준비
        String operation = "POST /v1/games/%d/years/%d/festival/matches/%d/word-puzzle/submissions"
                .formatted(gameId, year, matchId);
        Map<String, Object> input = Map.of("puzzleId", request.puzzleId(), "chipIds", chipIds);
        // 3. 처음 온 요청만 권한 확인 후 채점
        return idempotencyService.execute(memberId, key, true, operation, matchId, input,
                () -> resourceAccessService.requireGame(memberId, gameId),
                () -> new IdempotencyResult<>(HttpStatus.OK.value(),
                        grade(gameId, year, matchId, request.puzzleId(), chipIds)));
    }

    // 딸의 답안 채점, 딸과 상대(NPC)의 기록 저장
    private WordPuzzleSubmitResponse grade(long gameId, int year, long matchId,
                                           String puzzleId, List<String> chipIds) {
        // 1. 경기를 잠근 후 현재 문제인지 확인
        WordPuzzleMatch match = matchReader.readForUpdate(gameId, year, matchId);
        long questionId = requireCurrentQuestion(match, puzzleId);
        // 2. 딸의 답을 채점하고 기록과 놓은 칩 저장
        boolean correct = isCorrect(questionId, chipIds);
        FestivalPlay daughterPlay = savePlay(questionId, match.daughterEntrantId(), correct);
        saveChoice(daughterPlay, 1, chipIds.getFirst());
        saveChoice(daughterPlay, 2, chipIds.getLast());
        // 3. 상대(NPC)가 맞혔는지 판정하고 기록 저장 (놓은 칩은 없음)
        boolean opponentCorrect = opponentJudge.isCorrect(match.match().getBracketRound());
        FestivalPlay opponentPlay = savePlay(questionId, match.opponentEntrantId(), opponentCorrect);
        // 4. 경기 종료 시 승패 확정, 진행 중이면 현재 점수만 반환
        WordPuzzleMatch updated = match.withPlays(daughterPlay, opponentPlay);
        if (updated.isFinished()) {
            return finishMatch(updated, correct);
        }
        return new WordPuzzleSubmitResponse(true, correct, toMatch(updated, null), null, null);
    }

    // 승패 확정 후 다음 경기 또는 최종 결과 반환
    private WordPuzzleSubmitResponse finishMatch(WordPuzzleMatch match, boolean correct) {
        Festival festival = match.festival();
        // 1. 점수와 승패 저장 (딸이 이기면 다음 라운드 경기 생성)
        FestivalBracket bracket = bracketService.recordDaughterMatchResult(
                festival.getFestivalId(), match.match().getMatchId(), match.daughterScore(), match.opponentScore());
        Match finished = toMatch(match, match.daughterWins() ? "DAUGHTER" : "OPPONENT");
        // 2. 최종 순위가 아직 없다면 다음 경기 반환
        if (bracket.finalPlace() == null) {
            return new WordPuzzleSubmitResponse(true, correct, finished, findNextMatch(bracket), null);
        }
        // 3. 딸이 졌거나 결승을 마쳤다면 순위와 보상 확정
        FestivalResultResponse result = resultFinalizer.finalizeFestivalResult(
                festival.getFestivalId(), festival.getDaughterId(), festival.getGameYear(),
                festival.getEventKind(), bracket.finalPlace());
        return new WordPuzzleSubmitResponse(true, correct, finished, null, result);
    }

    // 빈칸 번호순 칩 ID 반환 (같은 빈칸이나 같은 칩을 두 번 보내면 400)
    private static List<String> requireChipIds(List<Placement> placements) {
        List<Placement> sorted = placements.stream()
                .sorted(Comparator.comparing(placement -> placement.slot()))
                .toList();
        Placement first = sorted.getFirst();
        Placement second = sorted.getLast();
        if (first.slot().equals(second.slot()) || first.chipId().equals(second.chipId())) {
            throw invalidInput("placements", "빈칸 1과 2에 서로 다른 칩을 놓아 주세요.");
        }
        return List.of(first.chipId(), second.chipId());
    }

    // 현재 문제만 제출 가능 (이미 답한 문제는 409, 그 밖의 문제는 400)
    private static long requireCurrentQuestion(WordPuzzleMatch match, String puzzleId) {
        long currentId = match.currentQuestion()
                .orElseThrow(() -> new BusinessException(ErrorCode.MATCH_ALREADY_FINISHED))
                .getFestivalQuestionId();
        if (puzzleId.equals(String.valueOf(currentId))) {
            return currentId;
        }
        boolean answered = match.questions().stream()
                .map(question -> question.getFestivalQuestionId())
                .filter(questionId -> puzzleId.equals(String.valueOf(questionId)))
                .anyMatch(questionId -> match.isAnswered(questionId));
        if (answered) {
            throw new BusinessException(ErrorCode.QUESTION_ALREADY_ANSWERED);
        }
        throw invalidInput("puzzleId", "현재 문제가 아닙니다.");
    }

    // 빈칸 2개가 모두 맞아야 정답 (문제에 없는 칩은 400)
    private boolean isCorrect(long questionId, List<String> chipIds) {
        if (!findChipIds(questionId).containsAll(chipIds)) {
            throw invalidInput("placements", "문제에 없는 칩입니다.");
        }
        return chipIds.equals(List.of(findAnswerChipId(questionId, 1), findAnswerChipId(questionId, 2)));
    }

    // 문제의 단어 칩 ID 조회
    private List<String> findChipIds(long questionId) {
        return partRepository.findByFestivalQuestionIdOrderByPartKindAscPartNoAsc(questionId).stream()
                .filter(part -> part.getPartKind() == FestivalPartKind.WORD_CHIP)
                .map(part -> String.valueOf(part.getPartId()))
                .toList();
    }

    // 빈칸의 정답 칩 ID 조회
    private String findAnswerChipId(long questionId, int slot) {
        return solutionRepository.findByFestivalQuestionIdAndAnswerRoleAndAnswerSlot(
                        questionId, FestivalAnswerRole.BLANK_CHIP, slot)
                .map(solution -> String.valueOf(solution.getPartId()))
                .orElseThrow(() -> new IllegalStateException(
                        "워드 퍼즐 정답 없음: questionId=" + questionId + ", slot=" + slot));
    }

    // 참가자의 제출 기록 저장 (정답 +1, 오답 -1)
    private FestivalPlay savePlay(long questionId, long entrantId, boolean correct) {
        return playRepository.save(FestivalPlay.builder()
                .festivalQuestionId(questionId)
                .entrantId(entrantId)
                .actionKind(FestivalPlayActionKind.SUBMIT)
                .isCorrect(correct)
                .scoreDelta(correct ? 1 : -1)
                .playedAt(OffsetDateTime.now(clock))
                .build());
    }

    // 딸이 빈칸에 놓은 칩 저장
    private void saveChoice(FestivalPlay play, int slot, String chipId) {
        choiceRepository.save(FestivalPlayChoice.builder()
                .playId(play.getPlayId())
                .choiceRole(FestivalPlayChoiceRole.BLANK_CHIP)
                .choiceSlot(slot)
                .partId(Long.valueOf(chipId))
                .build());
    }

    // 딸의 다음 경기 조회 (진행 중인 경기는 딸의 경기뿐)
    private static NextMatch findNextMatch(FestivalBracket bracket) {
        return bracket.matches().stream()
                .filter(match -> match.getMatchState() == FestivalMatchState.IN_PROGRESS)
                .findFirst()
                .map(match -> new NextMatch(
                        String.valueOf(match.getMatchId()), match.getBracketRound().toApiCode()))
                .orElseThrow(() -> new IllegalStateException("다음 경기 없음: festivalId=" + bracket.festivalId()));
    }

    // 경기 정보를 응답으로 변환 (진행 중이면 승자 null)
    private static Match toMatch(WordPuzzleMatch match, String winner) {
        return new Match(
                String.valueOf(match.match().getMatchId()),
                match.match().getBracketRound().toApiCode(),
                winner,
                new Score(match.daughterScore(), match.opponentScore()));
    }

    // 입력 오류 생성 (400 INVALID_INPUT)
    private static BusinessException invalidInput(String field, String reason) {
        return new BusinessException(ErrorCode.INVALID_INPUT, List.of(new ErrorResponse.FieldError(field, reason)));
    }
}