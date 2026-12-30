package com.parentingbystudy.backend.learning.content.service;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.integration.ai.client.ConceptGraphClient;
import com.parentingbystudy.backend.integration.ai.dto.ConceptGraphResponse;
import com.parentingbystudy.backend.learning.content.dto.response.LearningNoteResponse;
import com.parentingbystudy.backend.learning.content.dto.response.LearningNoteResponse.Block;
import com.parentingbystudy.backend.learning.content.dto.response.LearningNoteResponse.Chapter;
import com.parentingbystudy.backend.learning.content.dto.response.LearningNoteResponse.Link;
import com.parentingbystudy.backend.learning.content.dto.response.LearningNoteResponse.Source;
import com.parentingbystudy.backend.learning.content.repository.LearningNoteRepository;
import com.parentingbystudy.backend.learning.content.repository.LearningNoteRepository.BlockRow;
import com.parentingbystudy.backend.learning.content.repository.LearningNoteRepository.ConceptRow;
import com.parentingbystudy.backend.learning.progress.repository.SubtopicEntryRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
public class LearningNoteService {

    // 공통 SUBSCRIPTION_REQUIRED 문구는 다른 API도 쓰므로 노트 열람에서만 안내 문구를 바꾼다.
    static final String LOCKED_SUBJECT_MESSAGE = "구독해야 자료를 볼 수 있습니다.";

    private final SubtopicEntryRepository entryRepository;
    private final LearningNoteRepository notes;
    // 자료의 개념과 개념 관계(선행, 상하위, 혼동)를 AI 서버에서 가져온다. (AI-API-009)
    private final ConceptGraphClient conceptGraphClient;
    // DB 조회 부분만 트랜잭션으로 묶을 때 쓰는 도구
    private final TransactionTemplate readTransaction;

    public LearningNoteService(SubtopicEntryRepository entryRepository, LearningNoteRepository notes,
                               ConceptGraphClient conceptGraphClient, PlatformTransactionManager transactionManager) {
        this.entryRepository = entryRepository;
        this.notes = notes;
        this.conceptGraphClient = conceptGraphClient;
        // 여러 기능이 함께 쓰는 TransactionTemplate의 설정을 바꾸지 않도록 노트 전용으로 하나 만든다.
        this.readTransaction = new TransactionTemplate(transactionManager);
        this.readTransaction.setReadOnly(true);
        // 소주제 진입과 동시에 조회해도 현재 장과 공개 목록은 같은 시점의 값이어야 한다.
        this.readTransaction.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
    }

    // 노트 열람은 두 단계로 나눈다. (DOC-API-015, DOC-011)
    // 1단계: DB에서 노트를 읽고, 여기서 연 트랜잭션을 닫는다.
    // 2단계: AI 서버에 개념 관계를 물어 이전 단원 연결(links)을 만든다.
    // NOT_SUPPORTED는 "이 메서드는 트랜잭션 없이 시작한다"는 뜻이다. 트랜잭션을 연 다른 서비스가 이 메서드를 불러도
    // 그 트랜잭션을 잠시 멈추므로, 1단계는 항상 새 트랜잭션에서 읽고 2단계는 트랜잭션 밖에서 실행된다.
    // 주의: 멈춘 바깥 트랜잭션의 DB 연결까지 돌려주는 것은 아니다. AI 응답을 기다리는 동안 그 연결은 계속 잡혀 있으므로,
    // 되도록 트랜잭션 안에서 이 메서드를 부르지 않는다. 바깥에서 아직 커밋하지 않은 변경도 여기서는 보이지 않는다.
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public LearningNoteResponse read(long memberId, long gameId, long documentId) {
        LoadedNote loaded = readTransaction.execute(status -> load(memberId, gameId, documentId));
        // 여기부터는 트랜잭션 밖이다.
        List<Link> links = findLinks(loaded.currentChapterId(), loaded.concepts());
        return new LearningNoteResponse(Long.toString(documentId), Long.toString(loaded.currentChapterId()),
                loaded.chapters(), links);
    }

    // 1단계에서 읽은 내용. 트랜잭션이 끝난 뒤에도 쓸 수 있도록 필요한 값만 담아 넘긴다.
    private record LoadedNote(long currentChapterId, List<Chapter> chapters, List<ConceptRow> concepts) {
    }

    // 1단계: 열람 권한을 확인하고 공개된 장과 개념을 DB에서 읽는다. 반드시 readTransaction 안에서 부른다.
    private LoadedNote load(long memberId, long gameId, long documentId) {
        if (!entryRepository.ownsGame(memberId, gameId)) {
            throw new BusinessException(ErrorCode.GAME_ACCESS_DENIED);
        }
        var subject = notes.findSubject(documentId)
                .orElseThrow(() -> new BusinessException(ErrorCode.DOCUMENT_NOT_FOUND));
        if (subject.memberId() != memberId) {
            throw new BusinessException(ErrorCode.DOCUMENT_ACCESS_DENIED);
        }
        // 구독 만료로 잠긴 본인 과목은 다른 회원의 자료와 구분해 구독 안내를 보낸다. (DOC-API-015, AUTH-API-007)
        if (subject.locked()) {
            throw new BusinessException(ErrorCode.SUBSCRIPTION_REQUIRED, LOCKED_SUBJECT_MESSAGE, null);
        }
        if (subject.currentId() == null) {
            throw new BusinessException(ErrorCode.DOCUMENT_PROCESSING);
        }

        String document = Long.toString(documentId);
        var unlocked = notes.findUnlockedBlocks(memberId, documentId);
        // 공개된 장이 아직 준비되지 않았거나 칸이 없으면 일부 장만 담긴 노트를 반환하지 않는다. (DOC-API-015)
        if (unlocked.stream().anyMatch(row -> row.blockId() == null)) {
            throw new BusinessException(ErrorCode.DOCUMENT_PROCESSING);
        }
        var byChapter = unlocked.stream()
                .collect(Collectors.groupingBy(BlockRow::chapterId, LinkedHashMap::new, Collectors.toList()));
        if (!byChapter.containsKey(subject.currentId())) {
            throw new BusinessException(ErrorCode.DOCUMENT_PROCESSING);
        }
        var chapters = byChapter.values().stream().map(rows -> chapter(document, rows)).toList();
        // 연결을 만들 때 쓸 개념도 같은 트랜잭션에서 읽어, 위에서 읽은 장 목록과 시점이 어긋나지 않게 한다.
        return new LoadedNote(subject.currentId(), chapters, notes.findUnlockedConcepts(memberId, documentId));
    }

    // 2단계: 현재 장과 이전 장을 잇는 연결을 만든다. (DOC-011)
    // 연결은 노트에 덧붙이는 정보이므로, 만들지 못해도 노트 본문은 그대로 열려야 한다.
    private List<Link> findLinks(long currentChapterId, List<ConceptRow> concepts) {
        // 현재 장과 이전 장 양쪽에 개념이 있어야 연결이 생긴다.
        // 한쪽이라도 비어 있으면(예: 첫 단원) 결과가 항상 빈 목록이라, AI 서버를 부르지 않고 바로 끝낸다.
        boolean hasCurrent = concepts.stream().anyMatch(concept -> concept.chapterId() == currentChapterId);
        boolean hasPrevious = concepts.stream().anyMatch(concept -> concept.chapterId() != currentChapterId);
        if (!hasCurrent || !hasPrevious) {
            return List.of();
        }

        // 개념 관계는 회원 과목 번호(documentId)가 아니라 공통 자료 번호(sourceId)로 저장되어 있다.
        // 과목 하나는 원본 자료 하나에서 나오므로 모든 줄의 sourceId가 같다. 그래서 첫 줄의 값을 쓴다.
        long sourceId = concepts.getFirst().sourceId();
        try {
            ConceptGraphResponse graph = conceptGraphClient.getConceptGraph(sourceId);
            // 요청한 자료의 결과가 맞는지 확인한다. 다른 자료에도 같은 이름의 개념이 있을 수 있어,
            // 그대로 쓰면 엉뚱한 관계가 노트에 나온다. 번호가 없거나(null) 다르면 연결만 비운다. (AI-API-009)
            // 응답의 documentId는 문자열이므로 자료 번호도 문자열로 바꿔 비교한다.
            if (!Long.toString(sourceId).equals(graph.documentId())) {
                log.warn("이전 단원 연결 없이 정리 노트 반환. sourceId={}, cause=DOCUMENT_ID_MISMATCH", sourceId);
                return List.of();
            }
            return PriorUnitLinks.create(currentChapterId, concepts, ConceptRelation.from(graph));
        } catch (RuntimeException exception) {
            // AI 서버가 꺼져 있거나 응답이 잘못되어도 오류를 회원에게 보내지 않고 연결만 비운다.
            // 응답 내용에는 자료의 개념이 들어 있을 수 있어 로그에는 자료 번호와 오류 종류만 남긴다.
            String cause = exception instanceof BusinessException business
                    ? business.getErrorCode().name() : exception.getClass().getSimpleName();
            log.warn("이전 단원 연결 없이 정리 노트 반환. sourceId={}, cause={}", sourceId, cause);
            return List.of();
        }
    }

    private Chapter chapter(String document, List<BlockRow> rows) {
        var byBlock = rows.stream()
                .collect(Collectors.groupingBy(BlockRow::blockId, LinkedHashMap::new, Collectors.toList()));
        var blocks = byBlock.values().stream().map(group -> {
            var first = group.getFirst();
            // 준비 완료된 장의 필수 본문이 손상된 경우, 내용을 누락한 채 성공으로 응답하지 않는다.
            if (first.content() == null || first.content().isBlank()) {
                throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
            }
            var sources = group.stream().filter(row -> row.locatorId() != null)
                    // 원문 위치와 그 근거 문장을 한 쌍으로 담는다. 근거가 여러 개여도 서로 바뀌지 않는다.
                    .map(row -> new Source(document, location(row), row.evidenceExcerpt())).toList();
            // 근거가 없는 칸을 그대로 공개하거나 누락하지 않고, 노트 준비가 끝날 때까지 열람을 보류한다. (DOC-API-015, ERD 24)
            if (sources.isEmpty()) {
                throw new BusinessException(ErrorCode.DOCUMENT_PROCESSING);
            }
            return new Block(first.type(), first.content(), sources);
        }).toList();
        // 장 번호, 순서, 제목은 같은 장의 모든 줄에서 같으므로 첫 줄의 값을 쓴다.
        var first = rows.getFirst();
        return new Chapter(first.chapterId().toString(), first.no(), first.title(), blocks);
    }

    private String location(BlockRow row) {
        return SourceLocationFormatter.format(row.locatorId(), row.page(), row.startLine(), row.endLine(),
                row.heading(), row.paragraph());
    }
}
