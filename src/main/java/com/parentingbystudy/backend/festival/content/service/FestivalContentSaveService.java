package com.parentingbystudy.backend.festival.content.service;

import com.parentingbystudy.backend.festival.content.entity.FestivalAnswerRole;
import com.parentingbystudy.backend.festival.content.entity.FestivalPart;
import com.parentingbystudy.backend.festival.content.entity.FestivalPartKind;
import com.parentingbystudy.backend.festival.content.entity.FestivalQuestion;
import com.parentingbystudy.backend.festival.content.entity.FestivalSolution;
import com.parentingbystudy.backend.festival.content.repository.FestivalContentGenerationRepository;
import com.parentingbystudy.backend.festival.content.repository.FestivalPartRepository;
import com.parentingbystudy.backend.festival.content.repository.FestivalQuestionRepository;
import com.parentingbystudy.backend.festival.content.repository.FestivalSolutionRepository;
import com.parentingbystudy.backend.integration.ai.dto.FestivalContentResponse.Chip;
import com.parentingbystudy.backend.integration.ai.dto.FestivalContentResponse.Content;
import com.parentingbystudy.backend.integration.ai.dto.FestivalContentResponse.Evidence;
import com.parentingbystudy.backend.integration.ai.dto.FestivalContentResponse.Pair;
import com.parentingbystudy.backend.integration.ai.dto.FestivalContentResponse.Problem;
import com.parentingbystudy.backend.integration.ai.dto.FestivalContentResponse.Sentence;
import com.parentingbystudy.backend.integration.ai.dto.FestivalContentResponse.Source;
import com.parentingbystudy.backend.integration.ai.dto.FestivalContentResponse.Term;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// AI 서버가 만든 한 경기 분량의 문제를 종목별 규격으로 검증하고 저장한다. (AI-API-004, FES-007)
// 생성 순서에서 정답이 드러나지 않도록 문제와 보기의 순서를 섞는다.
@Service
@RequiredArgsConstructor
public class FestivalContentSaveService {

    private static final int BINGO_TERM_COUNT = 9;
    private static final int PROBLEM_COUNT = 3;
    private static final int CLAIM_COUNT = 3;
    private static final int PAIR_COUNT = 10;
    private static final int MATCHED_PAIR_COUNT = 5;
    private static final int MIN_CHIP_COUNT = 2;

    private static final String AI_BLANK_1 = "[빈칸1]";
    private static final String AI_BLANK_2 = "[빈칸2]";
    // 화면에 보내는 빈칸 표기 (FES-API-016)
    private static final String BLANK = "[ ___ ]";

    private final FestivalQuestionRepository questionRepository;
    private final FestivalPartRepository partRepository;
    private final FestivalSolutionRepository solutionRepository;
    private final FestivalContentGenerationRepository generationRepository;

    /**
     * 규격에 맞지 않는 콘텐츠는 IllegalArgumentException을 던지며 일부만 저장하지 않는다.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void saveContent(FestivalContentTarget target, Content content, List<Long> subtopicIds) {
        switch (target.eventKind()) {
            case SPEED_BINGO -> saveSpeedBingo(target.matchId(), content.terms(), subtopicIds);
            case PINPOINT -> savePinpoint(target.matchId(), content.problems(), subtopicIds);
            case SPEED_BELL -> saveSpeedBell(target.matchId(), content.pairs(), subtopicIds);
            case WORD_PUZZLE -> saveWordPuzzle(target.matchId(), content.problems(), subtopicIds);
        }
    }

    private void saveSpeedBingo(long matchId, List<Term> terms, List<Long> subtopicIds) {
        requireCount(terms, BINGO_TERM_COUNT, "빙고 용어");
        require(terms.stream().map(Term::term).distinct().count() == BINGO_TERM_COUNT, "빙고 용어가 중복됩니다.");
        SubtopicFinder subtopics = subtopicFinder(terms.stream().map(Term::sources), subtopicIds);

        Map<Term, FestivalPart> cells = new HashMap<>();
        int cellNo = 1;
        for (Term term : shuffled(terms)) {
            FestivalPart cell = partRepository.save(FestivalPart.builder()
                    .sharedMatchId(matchId)
                    .partKind(FestivalPartKind.BINGO_CELL)
                    .partNo(cellNo++)
                    .displayText(requireText(term.term()))
                    .build());
            savePartEvidence(cell, term.sources());
            cells.put(term, cell);
        }

        int questionNo = 1;
        for (Term term : shuffled(terms)) {
            FestivalQuestion question = saveQuestion(
                    matchId, questionNo++, subtopics.find(term.sources()), requireText(term.definition()), null);
            saveQuestionEvidence(question, term.sources());
            saveSolution(question, FestivalAnswerRole.BINGO_CELL, 1, cells.get(term));
        }
    }

    private void savePinpoint(long matchId, List<Problem> problems, List<Long> subtopicIds) {
        requireCount(problems, PROBLEM_COUNT, "핀포인트 문제");
        for (Problem problem : problems) {
            requireCount(problem.sentences(), CLAIM_COUNT, "핀포인트 주장");
            require(problem.evidences() != null && !problem.evidences().isEmpty(), "반박 근거가 없습니다.");
        }
        SubtopicFinder subtopics = subtopicFinder(
                problems.stream().flatMap(problem -> problem.evidences().stream()).map(Evidence::sources), subtopicIds);

        int questionNo = 1;
        for (Problem problem : problems) {
            String correctEvidenceId = requireText(problem.correctEvidenceId());
            Evidence correctEvidence = problem.evidences().stream()
                    .filter(evidence -> evidence != null && Objects.equals(evidence.evidenceId(), correctEvidenceId))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("정답 근거가 후보에 없습니다."));
            FestivalQuestion question = saveQuestion(
                    matchId, questionNo++, subtopics.find(correctEvidence.sources()), null,
                    requireText(problem.explanation()));

            Map<String, FestivalPart> claims = new HashMap<>();
            for (Sentence sentence : shuffled(problem.sentences())) {
                claims.put(sentence.sentenceId(),
                        saveQuestionPart(question, FestivalPartKind.CLAIM, claims.size() + 1, sentence.text()));
            }
            Map<String, FestivalPart> evidences = new HashMap<>();
            for (Evidence evidence : shuffled(problem.evidences())) {
                FestivalPart part = saveQuestionPart(
                        question, FestivalPartKind.EVIDENCE, evidences.size() + 1, evidence.excerpt());
                savePartEvidence(part, evidence.sources());
                evidences.put(evidence.evidenceId(), part);
            }
            saveSolution(question, FestivalAnswerRole.WRONG_CLAIM, 1, claims.get(problem.wrongSentenceId()));
            saveSolution(question, FestivalAnswerRole.REBUTTAL_EVIDENCE, 1, evidences.get(problem.correctEvidenceId()));
        }
    }

    private void saveSpeedBell(long matchId, List<Pair> pairs, List<Long> subtopicIds) {
        requireCount(pairs, PAIR_COUNT, "스피드벨 카드쌍");
        require(pairs.stream().filter(pair -> Boolean.TRUE.equals(pair.isMatch())).count() == MATCHED_PAIR_COUNT,
                "일치하는 카드쌍은 5개여야 합니다.");
        SubtopicFinder subtopics = subtopicFinder(pairs.stream().map(Pair::sources), subtopicIds);

        int questionNo = 1;
        for (Pair pair : shuffled(pairs)) {
            FestivalQuestion question = saveQuestion(
                    matchId, questionNo++, subtopics.find(pair.sources()), null, null);
            FestivalPart questionCard = saveQuestionPart(question, FestivalPartKind.QUESTION_CARD, 1, pair.question());
            FestivalPart answerCard = saveQuestionPart(question, FestivalPartKind.ANSWER_CARD, 1, pair.answer());
            savePartEvidence(questionCard, pair.sources());
            savePartEvidence(answerCard, pair.sources());
            // 정답 요소가 있는 문항만 일치하는 카드쌍으로 판정한다. (FES-004)
            require(pair.isMatch() != null, "일치 여부가 비어 있습니다.");
            if (Boolean.TRUE.equals(pair.isMatch())) {
                saveSolution(question, FestivalAnswerRole.MATCH_CARD, 1, answerCard);
            }
        }
    }

    private void saveWordPuzzle(long matchId, List<Problem> problems, List<Long> subtopicIds) {
        requireCount(problems, PROBLEM_COUNT, "워드 퍼즐 문제");
        SubtopicFinder subtopics = subtopicFinder(problems.stream().map(Problem::sources), subtopicIds);

        int questionNo = 1;
        for (Problem problem : problems) {
            String template = requireText(problem.template());
            int blank1 = template.indexOf(AI_BLANK_1);
            int blank2 = template.indexOf(AI_BLANK_2);
            require(blank1 >= 0 && blank2 >= 0, "워드 퍼즐 빈칸이 2개가 아닙니다.");
            require(problem.chips() != null && problem.chips().size() >= MIN_CHIP_COUNT, "단어 칩이 부족합니다.");

            FestivalQuestion question = saveQuestion(matchId, questionNo++, subtopics.find(problem.sources()),
                    template.replace(AI_BLANK_1, BLANK).replace(AI_BLANK_2, BLANK), null);
            saveQuestionEvidence(question, problem.sources());

            Map<String, FestivalPart> chips = new HashMap<>();
            for (Chip chip : shuffled(problem.chips())) {
                chips.put(chip.chipId(),
                        saveQuestionPart(question, FestivalPartKind.WORD_CHIP, chips.size() + 1, chip.text()));
            }
            // 화면에는 빈칸 번호가 없으므로 문장에서 먼저 나오는 빈칸을 1번으로 저장한다. (FES-API-005)
            boolean inOrder = blank1 < blank2;
            FestivalPart chip1 = chips.get(problem.correctBlank1ChipId());
            FestivalPart chip2 = chips.get(problem.correctBlank2ChipId());
            saveSolution(question, FestivalAnswerRole.BLANK_CHIP, 1, inOrder ? chip1 : chip2);
            saveSolution(question, FestivalAnswerRole.BLANK_CHIP, 2, inOrder ? chip2 : chip1);
        }
    }

    private FestivalQuestion saveQuestion(
            long matchId, int questionNo, long subtopicId, String prompt, String explanation) {
        return questionRepository.save(FestivalQuestion.builder()
                .matchId(matchId)
                .questionNo(questionNo)
                .subtopicId(subtopicId)
                .prompt(prompt)
                .explanation(explanation)
                .build());
    }

    private FestivalPart saveQuestionPart(FestivalQuestion question, FestivalPartKind kind, int partNo, String text) {
        return partRepository.save(FestivalPart.builder()
                .festivalQuestionId(question.getFestivalQuestionId())
                .partKind(kind)
                .partNo(partNo)
                .displayText(requireText(text))
                .build());
    }

    private void saveSolution(FestivalQuestion question, FestivalAnswerRole role, int slot, FestivalPart part) {
        require(part != null, "정답이 보기에 없습니다.");
        solutionRepository.save(FestivalSolution.builder()
                .festivalQuestionId(question.getFestivalQuestionId())
                .answerRole(role)
                .answerSlot(slot)
                .partId(part.getPartId())
                .build());
    }

    private void saveQuestionEvidence(FestivalQuestion question, List<Source> sources) {
        locatorIds(sources).forEach(locatorId ->
                generationRepository.saveQuestionEvidence(question.getFestivalQuestionId(), locatorId));
    }

    private void savePartEvidence(FestivalPart part, List<Source> sources) {
        locatorIds(sources).forEach(locatorId -> generationRepository.savePartEvidence(part.getPartId(), locatorId));
    }

    private SubtopicFinder subtopicFinder(Stream<List<Source>> sources, List<Long> subtopicIds) {
        Set<Long> locatorIds = sources
                .map(FestivalContentSaveService::locatorIds)
                .flatMap(Collection::stream)
                .collect(Collectors.toSet());
        return new SubtopicFinder(
                subtopicIds, generationRepository.findSubtopicIdsByLocator(locatorIds, subtopicIds));
    }

    private static List<Long> locatorIds(List<Source> sources) {
        require(sources != null && !sources.isEmpty(), "원문 근거가 없습니다.");
        return sources.stream()
                .map(source -> {
                    require(source != null, "원문 근거가 비어 있습니다.");
                    return Long.valueOf(requireText(source.locatorId()));
                })
                .distinct()
                .toList();
    }

    private static <T> List<T> shuffled(List<T> items) {
        List<T> copied = new ArrayList<>(items);
        Collections.shuffle(copied);
        return copied;
    }

    private static void requireCount(List<?> items, int count, String name) {
        require(items != null && items.size() == count, name + " 수가 " + count + "개가 아닙니다.");
    }

    private static String requireText(String text) {
        require(text != null && !text.isBlank(), "내용이 비어 있습니다.");
        return text;
    }

    private static void require(boolean valid, String message) {
        if (!valid) {
            throw new IllegalArgumentException(message);
        }
    }

    // AI 응답에는 소주제가 없으므로 원문 근거로 찾고, 연결된 소주제가 없으면 출제 범위의 첫 소주제를 사용한다.
    private record SubtopicFinder(List<Long> subtopicIds, Map<Long, Set<Long>> subtopicIdsByLocator) {

        private long find(List<Source> sources) {
            Set<Long> candidates = locatorIds(sources).stream()
                    .flatMap(locatorId -> subtopicIdsByLocator.getOrDefault(locatorId, Set.of()).stream())
                    .collect(Collectors.toSet());
            return subtopicIds.stream().filter(candidates::contains).findFirst().orElse(subtopicIds.getFirst());
        }
    }
}
