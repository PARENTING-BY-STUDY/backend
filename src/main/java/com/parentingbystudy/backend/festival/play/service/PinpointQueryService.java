package com.parentingbystudy.backend.festival.play.service;

import com.parentingbystudy.backend.festival.bracket.entity.FestivalEntrant;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatch;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatchSide;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatchSideResult;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatchState;
import com.parentingbystudy.backend.festival.bracket.repository.FestivalEntrantRepository;
import com.parentingbystudy.backend.festival.bracket.repository.FestivalMatchRepository;
import com.parentingbystudy.backend.festival.bracket.repository.FestivalMatchSideRepository;
import com.parentingbystudy.backend.festival.content.entity.FestivalPart;
import com.parentingbystudy.backend.festival.content.entity.FestivalPartKind;
import com.parentingbystudy.backend.festival.content.entity.FestivalQuestion;
import com.parentingbystudy.backend.festival.content.repository.FestivalPartRepository;
import com.parentingbystudy.backend.festival.content.repository.FestivalQuestionRepository;
import com.parentingbystudy.backend.festival.content.service.FestivalPartEvidenceReader;
import com.parentingbystudy.backend.festival.content.service.FestivalPartEvidenceSnapshot;
import com.parentingbystudy.backend.festival.content.service.PinpointFallbackContent;
import com.parentingbystudy.backend.festival.content.service.PinpointFallbackContentProvider;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.entity.FestivalState;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.festival.core.service.FestivalConstants;
import com.parentingbystudy.backend.festival.core.service.FestivalDaughterReader;
import com.parentingbystudy.backend.festival.core.service.FestivalDaughterSnapshot;
import com.parentingbystudy.backend.festival.play.dto.response.PinpointEvidenceResponse;
import com.parentingbystudy.backend.festival.play.dto.response.PinpointProblemResponse;
import com.parentingbystudy.backend.festival.play.dto.response.PinpointSentenceResponse;
import com.parentingbystudy.backend.festival.play.dto.response.PinpointSourceResponse;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlay;
import com.parentingbystudy.backend.festival.play.repository.FestivalPlayRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.ErrorResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PinpointQueryService {

    static final int REQUIRED_QUESTION_COUNT = 3;
    static final int REQUIRED_CLAIM_COUNT = 3;
    static final int WINS_TO_FINISH = 2;

    private final FestivalDaughterReader daughterReader;
    private final FestivalRepository festivalRepository;
    private final FestivalEntrantRepository entrantRepository;
    private final FestivalMatchRepository matchRepository;
    private final FestivalMatchSideRepository matchSideRepository;
    private final FestivalQuestionRepository festivalQuestionRepository;
    private final FestivalPartRepository festivalPartRepository;
    private final FestivalPlayRepository festivalPlayRepository;
    private final FestivalPartEvidenceReader partEvidenceReader;
    private final PinpointFallbackContentProvider fallbackContentProvider;

    /**
     * 핀포인트 경기의 현재 문제(주장 3문장과 반박 근거 후보)를 조회한다 (FES-API-014).
     * 정답·해설은 반환하지 않으며 채점이나 보상을 수행하지 않는다.
     */
    @Transactional(readOnly = true)
    public PinpointProblemResponse getPinpointProblem(Long memberId, Long gameId, int year, Long matchId) {
        validateParameters(gameId, year, matchId);

        FestivalDaughterSnapshot daughter = daughterReader.findById(gameId)
                .orElseThrow(() -> new BusinessException(ErrorCode.GAME_NOT_FOUND));

        if (!Objects.equals(daughter.memberId(), memberId)) {
            throw new BusinessException(ErrorCode.GAME_ACCESS_DENIED);
        }

        Festival festival = festivalRepository.findByDaughterIdAndGameYear(gameId, year)
                .orElseThrow(() -> new BusinessException(ErrorCode.FESTIVAL_EVENT_NOT_SELECTED));

        if (festival.getEventKind() != FestivalEventKind.PINPOINT) {
            throw new BusinessException(ErrorCode.FESTIVAL_EVENT_NOT_SELECTED);
        }

        FestivalMatch match = matchRepository.findById(matchId)
                .filter(found -> Objects.equals(found.getFestivalId(), festival.getFestivalId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.MATCH_NOT_FOUND));

        Long daughterEntrantId = validateMatchPlayable(festival, match);
        validateContentReady(festival.getContentState());

        List<FestivalQuestion> questions = festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(matchId);
        if (questions.isEmpty()) {
            return buildFallbackResponse(matchId);
        }

        if (questions.size() != REQUIRED_QUESTION_COUNT) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }

        return buildPersistedResponse(memberId, questions, daughterEntrantId);
    }

    private void validateParameters(Long gameId, int year, Long matchId) {
        if (gameId == null || gameId < 1) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError("gameId", "1 이상의 정수여야 합니다."))
            );
        }
        if (year < FestivalConstants.MIN_GAME_YEAR || year > FestivalConstants.MAX_GAME_YEAR) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError(
                            "year",
                            FestivalConstants.MIN_GAME_YEAR + "~" + FestivalConstants.MAX_GAME_YEAR + " 범위여야 합니다."
                    ))
            );
        }
        if (matchId == null || matchId < 1) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError("matchId", "1 이상의 정수여야 합니다."))
            );
        }
    }

    private Long validateMatchPlayable(Festival festival, FestivalMatch match) {
        List<FestivalEntrant> entrants = entrantRepository.findByFestivalIdOrderBySeedNoAsc(festival.getFestivalId());
        FestivalEntrant daughterEntrant = entrants.stream()
                .filter(FestivalEntrant::isDaughter)
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR));

        List<FestivalMatchSide> sides = matchSideRepository.findByMatchIdOrderBySideNoAsc(match.getMatchId());
        boolean daughterInMatch = sides.stream()
                .anyMatch(side -> Objects.equals(side.getEntrantId(), daughterEntrant.getEntrantId()));

        // 딸이 참가하지 않는 NPC 경기는 상태와 무관하게 진행 불가(409 MATCH_NOT_PLAYABLE)로 차단한다. (FES-API-014)
        if (!daughterInMatch) {
            throw new BusinessException(ErrorCode.MATCH_NOT_PLAYABLE);
        }
        if (sides.size() != 2) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }

        if (match.getMatchState() != FestivalMatchState.IN_PROGRESS) {
            throw new BusinessException(ErrorCode.MATCH_ALREADY_FINISHED);
        }

        if (festival.getFestivalState() == FestivalState.SKIPPED
                || festival.getFestivalState() == FestivalState.RUNAWAY_ABSENT) {
            throw new BusinessException(ErrorCode.MATCH_NOT_PLAYABLE);
        }

        validateTournamentTurnOrder(festival.getFestivalId(), match, daughterEntrant.getEntrantId());
        return daughterEntrant.getEntrantId();
    }

    private void validateTournamentTurnOrder(Long festivalId, FestivalMatch targetMatch, Long daughterEntrantId) {
        List<FestivalMatch> allMatches = matchRepository.findByFestivalId(festivalId);
        List<Long> matchIds = allMatches.stream()
                .map(FestivalMatch::getMatchId)
                .toList();

        if (matchIds.isEmpty()) {
            return;
        }

        Map<Long, FestivalMatch> matchById = allMatches.stream()
                .collect(Collectors.toMap(FestivalMatch::getMatchId, m -> m));

        for (FestivalMatchSide side : matchSideRepository.findByMatchIdIn(matchIds)) {
            if (!Objects.equals(side.getEntrantId(), daughterEntrantId)) {
                continue;
            }
            FestivalMatch otherMatch = matchById.get(side.getMatchId());
            if (otherMatch == null || Objects.equals(otherMatch.getMatchId(), targetMatch.getMatchId())) {
                continue;
            }
            if (side.getSideResult() == FestivalMatchSideResult.LOSE) {
                throw new BusinessException(ErrorCode.MATCH_NOT_PLAYABLE);
            }
            if (otherMatch.getBracketRound().ordinal() < targetMatch.getBracketRound().ordinal()
                    && otherMatch.getMatchState() != FestivalMatchState.COMPLETED) {
                throw new BusinessException(ErrorCode.MATCH_NOT_PLAYABLE);
            }
        }
    }

    private void validateContentReady(FestivalContentState contentState) {
        if (contentState == FestivalContentState.FAILED) {
            throw new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE);
        }
        if (contentState != FestivalContentState.COMPLETED) {
            throw new BusinessException(ErrorCode.FESTIVAL_CONTENT_NOT_READY);
        }
    }

    private PinpointProblemResponse buildFallbackResponse(Long matchId) {
        PinpointFallbackContent fallback = fallbackContentProvider.loadFallbackContent(matchId);
        PinpointFallbackContent.FallbackProblem firstProblem = fallback.problems().getFirst();

        List<PinpointSentenceResponse> sentences = firstProblem.sentences().stream()
                .map(sentence -> new PinpointSentenceResponse(sentence.sentenceId(), sentence.text()))
                .toList();

        List<PinpointEvidenceResponse> evidences = firstProblem.evidences().stream()
                .map(evidence -> new PinpointEvidenceResponse(
                        evidence.evidenceId(),
                        evidence.excerpt(),
                        new PinpointSourceResponse(
                                evidence.source().documentId(),
                                evidence.source().documentName(),
                                evidence.source().locator(),
                                evidence.source().sentence()
                        )
                ))
                .toList();

        return new PinpointProblemResponse(firstProblem.problemId(), sentences, evidences);
    }

    private PinpointProblemResponse buildPersistedResponse(
            Long memberId,
            List<FestivalQuestion> questions,
            Long daughterEntrantId
    ) {
        List<Long> questionIds = questions.stream()
                .map(FestivalQuestion::getFestivalQuestionId)
                .toList();

        List<FestivalPlay> plays = festivalPlayRepository.findByFestivalQuestionIdIn(questionIds);

        // 3전 2선승 조건에 따라 딸 또는 상대가 이미 2승을 달성한 경우 진행 종료로 차단한다. (FES-003)
        long daughterWins = plays.stream()
                .filter(play -> Objects.equals(play.getEntrantId(), daughterEntrantId))
                .filter(FestivalPlay::isCorrectAnswer)
                .count();
        long opponentWins = plays.stream()
                .filter(play -> !Objects.equals(play.getEntrantId(), daughterEntrantId))
                .filter(FestivalPlay::isCorrectAnswer)
                .count();
        if (daughterWins >= WINS_TO_FINISH || opponentWins >= WINS_TO_FINISH) {
            throw new BusinessException(ErrorCode.MATCH_ALREADY_FINISHED);
        }

        Set<Long> daughterAnsweredQuestionIds = plays.stream()
                .filter(play -> Objects.equals(play.getEntrantId(), daughterEntrantId))
                .map(FestivalPlay::getFestivalQuestionId)
                .collect(Collectors.toSet());

        FestivalQuestion currentQuestion = questions.stream()
                .filter(question -> !daughterAnsweredQuestionIds.contains(question.getFestivalQuestionId()))
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.MATCH_ALREADY_FINISHED));

        List<FestivalPart> parts = festivalPartRepository.findByFestivalQuestionIdOrderByPartKindAscPartNoAsc(
                currentQuestion.getFestivalQuestionId()
        );

        List<FestivalPart> claimParts = new ArrayList<>();
        List<FestivalPart> evidenceParts = new ArrayList<>();
        for (FestivalPart part : parts) {
            if (part.getPartKind() == FestivalPartKind.CLAIM) {
                claimParts.add(part);
            } else if (part.getPartKind() == FestivalPartKind.EVIDENCE) {
                evidenceParts.add(part);
            }
        }

        if (claimParts.size() != REQUIRED_CLAIM_COUNT || evidenceParts.isEmpty()) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }

        List<Long> evidencePartIds = evidenceParts.stream()
                .map(FestivalPart::getPartId)
                .toList();
        Map<Long, FestivalPartEvidenceSnapshot> evidenceSnapshots = partEvidenceReader.findByMemberIdAndPartIds(
                memberId,
                evidencePartIds
        );

        List<PinpointSentenceResponse> sentences = claimParts.stream()
                .map(claim -> new PinpointSentenceResponse(
                        String.valueOf(claim.getPartId()),
                        claim.getDisplayText()
                ))
                .toList();

        List<PinpointEvidenceResponse> evidences = evidenceParts.stream()
                .map(evidencePart -> toEvidenceResponse(evidencePart, evidenceSnapshots.get(evidencePart.getPartId())))
                .toList();

        return new PinpointProblemResponse(
                String.valueOf(currentQuestion.getFestivalQuestionId()),
                sentences,
                evidences
        );
    }

    private PinpointEvidenceResponse toEvidenceResponse(
            FestivalPart evidencePart,
            FestivalPartEvidenceSnapshot snapshot
    ) {
        if (snapshot == null) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }
        String sentence = (snapshot.sentence() == null || snapshot.sentence().isBlank())
                ? evidencePart.getDisplayText()
                : snapshot.sentence();

        return new PinpointEvidenceResponse(
                String.valueOf(evidencePart.getPartId()),
                evidencePart.getDisplayText(),
                new PinpointSourceResponse(
                        snapshot.documentId(),
                        snapshot.documentName(),
                        snapshot.locator(),
                        sentence
                )
        );
    }
}
