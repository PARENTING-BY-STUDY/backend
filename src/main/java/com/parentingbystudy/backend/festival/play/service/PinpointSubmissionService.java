package com.parentingbystudy.backend.festival.play.service;

import com.parentingbystudy.backend.festival.bracket.entity.FestivalEntrant;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatch;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatchSide;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatchSideResult;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatchState;
import com.parentingbystudy.backend.festival.bracket.repository.FestivalEntrantRepository;
import com.parentingbystudy.backend.festival.bracket.repository.FestivalMatchRepository;
import com.parentingbystudy.backend.festival.bracket.repository.FestivalMatchSideRepository;
import com.parentingbystudy.backend.festival.bracket.service.FestivalBracket;
import com.parentingbystudy.backend.festival.bracket.service.FestivalBracketService;
import com.parentingbystudy.backend.festival.content.entity.FestivalAnswerRole;
import com.parentingbystudy.backend.festival.content.entity.FestivalPart;
import com.parentingbystudy.backend.festival.content.entity.FestivalPartKind;
import com.parentingbystudy.backend.festival.content.entity.FestivalQuestion;
import com.parentingbystudy.backend.festival.content.entity.FestivalSolution;
import com.parentingbystudy.backend.festival.content.repository.FestivalPartRepository;
import com.parentingbystudy.backend.festival.content.repository.FestivalQuestionRepository;
import com.parentingbystudy.backend.festival.content.repository.FestivalSolutionRepository;
import com.parentingbystudy.backend.festival.content.service.FestivalPartEvidenceReader;
import com.parentingbystudy.backend.festival.content.service.FestivalPartEvidenceSnapshot;
import com.parentingbystudy.backend.festival.content.service.PinpointFallbackContent;
import com.parentingbystudy.backend.festival.content.service.PinpointFallbackContentProvider;
import com.parentingbystudy.backend.festival.core.dto.response.FestivalResultResponse;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.entity.FestivalState;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.festival.core.service.FestivalConstants;
import com.parentingbystudy.backend.festival.core.service.FestivalDaughterReader;
import com.parentingbystudy.backend.festival.core.service.FestivalDaughterSnapshot;
import com.parentingbystudy.backend.festival.play.dto.request.PinpointSubmitRequest;
import com.parentingbystudy.backend.festival.play.dto.response.PinpointAnswerEvidenceResponse;
import com.parentingbystudy.backend.festival.play.dto.response.PinpointAnswerResponse;
import com.parentingbystudy.backend.festival.play.dto.response.PinpointMatchSummaryResponse;
import com.parentingbystudy.backend.festival.play.dto.response.PinpointNextMatchResponse;
import com.parentingbystudy.backend.festival.play.dto.response.PinpointScoreResponse;
import com.parentingbystudy.backend.festival.play.dto.response.PinpointSourceResponse;
import com.parentingbystudy.backend.festival.play.dto.response.PinpointSubmitResponse;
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
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PinpointSubmissionService {

    static final int REQUIRED_QUESTION_COUNT = 3;
    static final int REQUIRED_CLAIM_COUNT = 3;
    static final int WINS_TO_FINISH = 2;

    private static final int DEFAULT_SLOT = 1;
    private static final String WINNER_DAUGHTER = "DAUGHTER";
    private static final String WINNER_OPPONENT = "OPPONENT";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Seoul");

    private final FestivalDaughterReader daughterReader;
    private final FestivalRepository festivalRepository;
    private final FestivalEntrantRepository entrantRepository;
    private final FestivalMatchRepository matchRepository;
    private final FestivalMatchSideRepository matchSideRepository;
    private final FestivalQuestionRepository festivalQuestionRepository;
    private final FestivalPartRepository festivalPartRepository;
    private final FestivalSolutionRepository festivalSolutionRepository;
    private final FestivalPlayRepository festivalPlayRepository;
    private final FestivalPlayChoiceRepository festivalPlayChoiceRepository;
    private final FestivalPartEvidenceReader partEvidenceReader;
    private final PinpointOpponentJudge opponentJudge;
    private final FestivalBracketService festivalBracketService;
    private final FestivalResultFinalizer festivalResultFinalizer;
    private final PinpointFallbackContentProvider fallbackContentProvider;
    private final Clock clock;

    @Autowired
    public PinpointSubmissionService(
            FestivalDaughterReader daughterReader,
            FestivalRepository festivalRepository,
            FestivalEntrantRepository entrantRepository,
            FestivalMatchRepository matchRepository,
            FestivalMatchSideRepository matchSideRepository,
            FestivalQuestionRepository festivalQuestionRepository,
            FestivalPartRepository festivalPartRepository,
            FestivalSolutionRepository festivalSolutionRepository,
            FestivalPlayRepository festivalPlayRepository,
            FestivalPlayChoiceRepository festivalPlayChoiceRepository,
            FestivalPartEvidenceReader partEvidenceReader,
            PinpointOpponentJudge opponentJudge,
            FestivalBracketService festivalBracketService,
            FestivalResultFinalizer festivalResultFinalizer,
            PinpointFallbackContentProvider fallbackContentProvider
    ) {
        this(
                daughterReader,
                festivalRepository,
                entrantRepository,
                matchRepository,
                matchSideRepository,
                festivalQuestionRepository,
                festivalPartRepository,
                festivalSolutionRepository,
                festivalPlayRepository,
                festivalPlayChoiceRepository,
                partEvidenceReader,
                opponentJudge,
                festivalBracketService,
                festivalResultFinalizer,
                fallbackContentProvider,
                Clock.system(BUSINESS_ZONE)
        );
    }

    PinpointSubmissionService(
            FestivalDaughterReader daughterReader,
            FestivalRepository festivalRepository,
            FestivalEntrantRepository entrantRepository,
            FestivalMatchRepository matchRepository,
            FestivalMatchSideRepository matchSideRepository,
            FestivalQuestionRepository festivalQuestionRepository,
            FestivalPartRepository festivalPartRepository,
            FestivalSolutionRepository festivalSolutionRepository,
            FestivalPlayRepository festivalPlayRepository,
            FestivalPlayChoiceRepository festivalPlayChoiceRepository,
            FestivalPartEvidenceReader partEvidenceReader,
            PinpointOpponentJudge opponentJudge,
            FestivalBracketService festivalBracketService,
            FestivalResultFinalizer festivalResultFinalizer,
            PinpointFallbackContentProvider fallbackContentProvider,
            Clock clock
    ) {
        this.daughterReader = daughterReader;
        this.festivalRepository = festivalRepository;
        this.entrantRepository = entrantRepository;
        this.matchRepository = matchRepository;
        this.matchSideRepository = matchSideRepository;
        this.festivalQuestionRepository = festivalQuestionRepository;
        this.festivalPartRepository = festivalPartRepository;
        this.festivalSolutionRepository = festivalSolutionRepository;
        this.festivalPlayRepository = festivalPlayRepository;
        this.festivalPlayChoiceRepository = festivalPlayChoiceRepository;
        this.partEvidenceReader = partEvidenceReader;
        this.opponentJudge = opponentJudge;
        this.festivalBracketService = festivalBracketService;
        this.festivalResultFinalizer = festivalResultFinalizer;
        this.fallbackContentProvider = fallbackContentProvider;
        this.clock = clock;
    }

    /**
     * 핀포인트 문제의 틀린 문장·반박 근거 답안을 채점하고 3전 2선승 경기 결과와 다음 대진(또는 최종 결과)을 반영한다 (FES-API-003).
     * 채점은 저장된 정답과 비교하며 AI를 호출하지 않는다. 문장과 근거를 모두 맞혀야 1승으로 인정하며 정오와 무관하게 정답·근거·해설을 반환한다.
     */
    @Transactional
    public PinpointSubmitResponse submitAnswer(
            Long memberId,
            Long gameId,
            int year,
            Long matchId,
            PinpointSubmitRequest request
    ) {
        validateParameters(gameId, year, matchId, request);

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

        FestivalMatch match = matchRepository.findByIdForUpdate(matchId)
                .filter(found -> Objects.equals(found.getFestivalId(), festival.getFestivalId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.MATCH_NOT_FOUND));

        MatchParticipants participants = validateMatchPlayable(festival, match);
        validateContentReady(festival.getContentState());

        List<FestivalQuestion> questions = festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(matchId);
        if (questions.isEmpty()) {
            return submitAgainstFallback(match, request);
        }

        if (questions.size() != REQUIRED_QUESTION_COUNT) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }

        return submitAgainstPersisted(memberId, festival, gameId, year, match, participants, questions, request);
    }

    private void validateParameters(Long gameId, int year, Long matchId, PinpointSubmitRequest request) {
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
        if (request == null || request.problemId() == null || request.problemId().isBlank()) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError("problemId", "problemId는 필수입니다."))
            );
        }
        if (request.sentenceId() == null || request.sentenceId().isBlank()) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError("sentenceId", "sentenceId는 필수입니다."))
            );
        }
        if (request.evidenceId() == null || request.evidenceId().isBlank()) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError("evidenceId", "evidenceId는 필수입니다."))
            );
        }
    }

    private MatchParticipants validateMatchPlayable(Festival festival, FestivalMatch match) {
        List<FestivalEntrant> entrants = entrantRepository.findByFestivalIdOrderBySeedNoAsc(festival.getFestivalId());
        FestivalEntrant daughterEntrant = entrants.stream()
                .filter(FestivalEntrant::isDaughter)
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR));

        List<FestivalMatchSide> sides = matchSideRepository.findByMatchIdOrderBySideNoAsc(match.getMatchId());
        boolean daughterInMatch = sides.stream()
                .anyMatch(side -> Objects.equals(side.getEntrantId(), daughterEntrant.getEntrantId()));

        // 딸이 참가하지 않는 NPC 경기는 상태와 무관하게 진행 불가(409 MATCH_NOT_PLAYABLE)로 차단한다. (FES-API-003)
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

        Long opponentEntrantId = sides.stream()
                .map(FestivalMatchSide::getEntrantId)
                .filter(id -> !Objects.equals(id, daughterEntrant.getEntrantId()))
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR));

        return new MatchParticipants(daughterEntrant.getEntrantId(), opponentEntrantId);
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
        // 채점 시에는 AI를 호출하지 않으므로 503 없이 콘텐츠 미완료 상태만 409로 차단한다. (FES-API-003)
        if (contentState != FestivalContentState.COMPLETED) {
            throw new BusinessException(ErrorCode.FESTIVAL_CONTENT_NOT_READY);
        }
    }

    private PinpointSubmitResponse submitAgainstFallback(FestivalMatch match, PinpointSubmitRequest request) {
        PinpointFallbackContent fallback = fallbackContentProvider.loadFallbackContent(match.getMatchId());
        String trimmedProblemId = request.problemId().trim();
        String trimmedSentenceId = request.sentenceId().trim();
        String trimmedEvidenceId = request.evidenceId().trim();

        PinpointFallbackContent.FallbackProblem problem = fallback.problems().stream()
                .filter(candidate -> candidate.problemId().equals(trimmedProblemId))
                .findFirst()
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.INVALID_INPUT,
                        List.of(new ErrorResponse.FieldError("problemId", "현재 진행 중인 문제가 아닙니다."))
                ));

        boolean validSentence = problem.sentences().stream()
                .anyMatch(sentence -> sentence.sentenceId().equals(trimmedSentenceId));
        if (!validSentence) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError("sentenceId", "문제에 없는 문장입니다."))
            );
        }

        boolean validEvidence = problem.evidences().stream()
                .anyMatch(evidence -> evidence.evidenceId().equals(trimmedEvidenceId));
        if (!validEvidence) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError("evidenceId", "문제에 없는 근거입니다."))
            );
        }

        PinpointFallbackContent.FallbackAnswer answer = problem.answer();
        if (answer == null) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }
        PinpointFallbackContent.FallbackEvidence answerEvidence = problem.evidences().stream()
                .filter(evidence -> evidence.evidenceId().equals(answer.evidenceId()))
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR));

        boolean correct = answer.sentenceId().equals(trimmedSentenceId)
                && answer.evidenceId().equals(trimmedEvidenceId);

        PinpointAnswerResponse answerResponse = new PinpointAnswerResponse(
                answer.sentenceId(),
                answer.evidenceId(),
                new PinpointAnswerEvidenceResponse(
                        answerEvidence.excerpt(),
                        new PinpointSourceResponse(
                                answerEvidence.source().documentId(),
                                answerEvidence.source().documentName(),
                                answerEvidence.source().locator(),
                                answerEvidence.source().sentence()
                        )
                ),
                answer.explanation()
        );

        PinpointMatchSummaryResponse matchSummary = new PinpointMatchSummaryResponse(
                String.valueOf(match.getMatchId()),
                match.getBracketRound().toApiCode(),
                null,
                new PinpointScoreResponse(correct ? 1 : 0, 0)
        );

        return new PinpointSubmitResponse(
                true,
                correct,
                answerResponse,
                matchSummary,
                null,
                null
        );
    }

    private PinpointSubmitResponse submitAgainstPersisted(
            Long memberId,
            Festival festival,
            Long gameId,
            int year,
            FestivalMatch match,
            MatchParticipants participants,
            List<FestivalQuestion> questions,
            PinpointSubmitRequest request
    ) {
        Long targetQuestionId = parseId(request.problemId(), "problemId", "유효한 문제 ID가 아닙니다.");

        Map<Long, FestivalQuestion> questionById = questions.stream()
                .collect(Collectors.toMap(FestivalQuestion::getFestivalQuestionId, q -> q));
        if (!questionById.containsKey(targetQuestionId)) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError("problemId", "현재 진행 중인 문제가 아닙니다."))
            );
        }

        List<Long> questionIds = questions.stream()
                .map(FestivalQuestion::getFestivalQuestionId)
                .toList();
        List<FestivalPlay> existingPlays = festivalPlayRepository.findByFestivalQuestionIdIn(questionIds);

        long existingDaughterWins = existingPlays.stream()
                .filter(play -> Objects.equals(play.getEntrantId(), participants.daughterEntrantId()))
                .filter(FestivalPlay::isCorrectAnswer)
                .count();
        long existingOpponentWins = existingPlays.stream()
                .filter(play -> Objects.equals(play.getEntrantId(), participants.opponentEntrantId()))
                .filter(FestivalPlay::isCorrectAnswer)
                .count();

        if (existingDaughterWins >= WINS_TO_FINISH || existingOpponentWins >= WINS_TO_FINISH) {
            throw new BusinessException(ErrorCode.MATCH_ALREADY_FINISHED);
        }

        Set<Long> daughterAnsweredQuestionIds = existingPlays.stream()
                .filter(play -> Objects.equals(play.getEntrantId(), participants.daughterEntrantId()))
                .map(FestivalPlay::getFestivalQuestionId)
                .collect(Collectors.toSet());

        if (daughterAnsweredQuestionIds.size() >= questions.size()) {
            throw new BusinessException(ErrorCode.MATCH_ALREADY_FINISHED);
        }

        if (daughterAnsweredQuestionIds.contains(targetQuestionId)) {
            throw new BusinessException(ErrorCode.QUESTION_ALREADY_ANSWERED);
        }

        FestivalQuestion currentQuestion = questions.stream()
                .filter(question -> !daughterAnsweredQuestionIds.contains(question.getFestivalQuestionId()))
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.MATCH_ALREADY_FINISHED));

        if (!Objects.equals(currentQuestion.getFestivalQuestionId(), targetQuestionId)) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError("problemId", "현재 진행 중인 문제가 아닙니다."))
            );
        }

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

        Set<Long> claimPartIds = claimParts.stream()
                .map(FestivalPart::getPartId)
                .collect(Collectors.toSet());
        Map<Long, FestivalPart> evidenceByPartId = evidenceParts.stream()
                .collect(Collectors.toMap(FestivalPart::getPartId, part -> part));

        Long selectedSentenceId = parseId(request.sentenceId(), "sentenceId", "문제에 없는 문장입니다.");
        if (!claimPartIds.contains(selectedSentenceId)) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError("sentenceId", "문제에 없는 문장입니다."))
            );
        }

        Long selectedEvidenceId = parseId(request.evidenceId(), "evidenceId", "문제에 없는 근거입니다.");
        if (!evidenceByPartId.containsKey(selectedEvidenceId)) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError("evidenceId", "문제에 없는 근거입니다."))
            );
        }

        FestivalSolution wrongClaimSolution = festivalSolutionRepository
                .findByFestivalQuestionIdAndAnswerRoleAndAnswerSlot(
                        currentQuestion.getFestivalQuestionId(),
                        FestivalAnswerRole.WRONG_CLAIM,
                        DEFAULT_SLOT
                )
                .orElseThrow(() -> new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR));

        FestivalSolution rebuttalEvidenceSolution = festivalSolutionRepository
                .findByFestivalQuestionIdAndAnswerRoleAndAnswerSlot(
                        currentQuestion.getFestivalQuestionId(),
                        FestivalAnswerRole.REBUTTAL_EVIDENCE,
                        DEFAULT_SLOT
                )
                .orElseThrow(() -> new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR));

        Long answerSentenceId = wrongClaimSolution.getPartId();
        Long answerEvidenceId = rebuttalEvidenceSolution.getPartId();
        FestivalPart answerEvidencePart = evidenceByPartId.get(answerEvidenceId);
        if (!claimPartIds.contains(answerSentenceId) || answerEvidencePart == null) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }

        Map<Long, FestivalPartEvidenceSnapshot> evidenceSnapshots = partEvidenceReader.findByMemberIdAndPartIds(
                memberId,
                List.of(answerEvidenceId)
        );
        FestivalPartEvidenceSnapshot answerSnapshot = evidenceSnapshots.get(answerEvidenceId);
        if (answerSnapshot == null) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }

        // 문장과 반박 근거를 모두 맞혀야 1승이며 부분 점수는 없다. (FES-API-003, FES-003)
        boolean daughterCorrect = Objects.equals(selectedSentenceId, answerSentenceId)
                && Objects.equals(selectedEvidenceId, answerEvidenceId);
        OffsetDateTime now = OffsetDateTime.now(clock);

        FestivalPlay savedDaughterPlay = festivalPlayRepository.save(FestivalPlay.builder()
                .festivalQuestionId(currentQuestion.getFestivalQuestionId())
                .entrantId(participants.daughterEntrantId())
                .actionKind(FestivalPlayActionKind.SUBMIT)
                .isCorrect(daughterCorrect)
                .scoreDelta(daughterCorrect ? 1 : 0)
                .playedAt(now)
                .build());

        festivalPlayChoiceRepository.save(FestivalPlayChoice.builder()
                .playId(savedDaughterPlay.getPlayId())
                .choiceRole(FestivalPlayChoiceRole.WRONG_CLAIM)
                .choiceSlot(DEFAULT_SLOT)
                .partId(selectedSentenceId)
                .build());

        festivalPlayChoiceRepository.save(FestivalPlayChoice.builder()
                .playId(savedDaughterPlay.getPlayId())
                .choiceRole(FestivalPlayChoiceRole.REBUTTAL_EVIDENCE)
                .choiceSlot(DEFAULT_SLOT)
                .partId(selectedEvidenceId)
                .build());

        boolean opponentAlreadyPlayed = existingPlays.stream()
                .anyMatch(play -> Objects.equals(play.getFestivalQuestionId(), currentQuestion.getFestivalQuestionId())
                        && Objects.equals(play.getEntrantId(), participants.opponentEntrantId()));

        boolean opponentCorrectNow = false;
        if (!opponentAlreadyPlayed) {
            opponentCorrectNow = opponentJudge.isOpponentCorrect(match.getBracketRound());
            FestivalPlay savedOpponentPlay = festivalPlayRepository.save(FestivalPlay.builder()
                    .festivalQuestionId(currentQuestion.getFestivalQuestionId())
                    .entrantId(participants.opponentEntrantId())
                    .actionKind(FestivalPlayActionKind.SUBMIT)
                    .isCorrect(opponentCorrectNow)
                    .scoreDelta(opponentCorrectNow ? 1 : 0)
                    .playedAt(now)
                    .build());

            if (opponentCorrectNow) {
                festivalPlayChoiceRepository.save(FestivalPlayChoice.builder()
                        .playId(savedOpponentPlay.getPlayId())
                        .choiceRole(FestivalPlayChoiceRole.WRONG_CLAIM)
                        .choiceSlot(DEFAULT_SLOT)
                        .partId(answerSentenceId)
                        .build());

                festivalPlayChoiceRepository.save(FestivalPlayChoice.builder()
                        .playId(savedOpponentPlay.getPlayId())
                        .choiceRole(FestivalPlayChoiceRole.REBUTTAL_EVIDENCE)
                        .choiceSlot(DEFAULT_SLOT)
                        .partId(answerEvidenceId)
                        .build());
            }
        }

        PinpointAnswerResponse answerResponse = buildAnswerResponse(
                answerSentenceId,
                answerEvidencePart,
                answerSnapshot,
                currentQuestion.getExplanation()
        );

        int wins = (int) existingDaughterWins + (daughterCorrect ? 1 : 0);
        int losses = (int) existingOpponentWins + (opponentCorrectNow ? 1 : 0);
        int answeredCountAfter = daughterAnsweredQuestionIds.size() + 1;

        // 먼저 2승을 얻으면 즉시 종료하고, 없으면 3문제 뒤 정답 수를 비교해 동점이면 딸이 승리한다. (FES-003)
        boolean matchFinished = wins >= WINS_TO_FINISH
                || losses >= WINS_TO_FINISH
                || answeredCountAfter >= REQUIRED_QUESTION_COUNT;

        if (!matchFinished) {
            PinpointMatchSummaryResponse inProgressMatch = new PinpointMatchSummaryResponse(
                    String.valueOf(match.getMatchId()),
                    match.getBracketRound().toApiCode(),
                    null,
                    new PinpointScoreResponse(wins, losses)
            );
            return new PinpointSubmitResponse(
                    true,
                    daughterCorrect,
                    answerResponse,
                    inProgressMatch,
                    null,
                    null
            );
        }

        boolean daughterWon = wins >= losses;

        FestivalBracket updatedBracket = festivalBracketService.recordDaughterMatchResult(
                festival.getFestivalId(),
                match.getMatchId(),
                wins,
                losses,
                daughterWon
        );

        PinpointMatchSummaryResponse finishedMatch = new PinpointMatchSummaryResponse(
                String.valueOf(match.getMatchId()),
                match.getBracketRound().toApiCode(),
                daughterWon ? WINNER_DAUGHTER : WINNER_OPPONENT,
                new PinpointScoreResponse(wins, losses)
        );

        if (updatedBracket.finalPlace() == null) {
            PinpointNextMatchResponse nextMatch = findNextDaughterMatch(
                    updatedBracket,
                    participants.daughterEntrantId()
            );
            return new PinpointSubmitResponse(
                    true,
                    daughterCorrect,
                    answerResponse,
                    finishedMatch,
                    nextMatch,
                    null
            );
        }

        FestivalResultResponse finalResult = festivalResultFinalizer.finalizeFestivalResult(
                festival.getFestivalId(),
                gameId,
                year,
                festival.getEventKind(),
                updatedBracket.finalPlace()
        );

        return new PinpointSubmitResponse(
                true,
                daughterCorrect,
                answerResponse,
                finishedMatch,
                null,
                finalResult
        );
    }

    private PinpointAnswerResponse buildAnswerResponse(
            Long answerSentenceId,
            FestivalPart answerEvidencePart,
            FestivalPartEvidenceSnapshot snapshot,
            String explanation
    ) {
        String excerpt = answerEvidencePart.getDisplayText();
        return new PinpointAnswerResponse(
                String.valueOf(answerSentenceId),
                String.valueOf(answerEvidencePart.getPartId()),
                new PinpointAnswerEvidenceResponse(
                        excerpt,
                        new PinpointSourceResponse(
                                snapshot.documentId(),
                                snapshot.documentName(),
                                snapshot.locator(),
                                excerpt
                        )
                ),
                explanation == null ? "" : explanation
        );
    }

    private PinpointNextMatchResponse findNextDaughterMatch(FestivalBracket bracket, Long daughterEntrantId) {
        for (FestivalMatch candidate : bracket.matches()) {
            if (candidate.getMatchState() != FestivalMatchState.IN_PROGRESS) {
                continue;
            }
            List<FestivalMatchSide> sides = bracket.sidesByMatchId()
                    .getOrDefault(candidate.getMatchId(), List.of());
            boolean involvesDaughter = sides.stream()
                    .anyMatch(side -> Objects.equals(side.getEntrantId(), daughterEntrantId));
            if (involvesDaughter) {
                return new PinpointNextMatchResponse(
                        String.valueOf(candidate.getMatchId()),
                        candidate.getBracketRound().toApiCode()
                );
            }
        }
        return null;
    }

    private Long parseId(String raw, String field, String reason) {
        if (raw == null || raw.isBlank()) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError(field, reason))
            );
        }
        try {
            long parsed = Long.parseLong(raw.trim());
            if (parsed < 1) {
                throw new BusinessException(
                        ErrorCode.INVALID_INPUT,
                        List.of(new ErrorResponse.FieldError(field, reason))
                );
            }
            return parsed;
        } catch (NumberFormatException ex) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError(field, reason))
            );
        }
    }

    private record MatchParticipants(Long daughterEntrantId, Long opponentEntrantId) {
    }
}
