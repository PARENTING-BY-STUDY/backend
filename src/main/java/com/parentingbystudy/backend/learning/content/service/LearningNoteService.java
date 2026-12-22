package com.parentingbystudy.backend.learning.content.service;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.learning.content.dto.response.LearningNoteResponse;
import com.parentingbystudy.backend.learning.content.dto.response.LearningNoteResponse.Block;
import com.parentingbystudy.backend.learning.content.dto.response.LearningNoteResponse.Chapter;
import com.parentingbystudy.backend.learning.content.dto.response.LearningNoteResponse.Link;
import com.parentingbystudy.backend.learning.content.dto.response.LearningNoteResponse.Source;
import com.parentingbystudy.backend.learning.content.repository.LearningNoteRepository;
import com.parentingbystudy.backend.learning.content.repository.LearningNoteRepository.BlockRow;
import com.parentingbystudy.backend.learning.progress.repository.SubtopicEntryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class LearningNoteService {

    // 공통 SUBSCRIPTION_REQUIRED 문구는 다른 API도 쓰므로 노트 열람에서만 안내 문구를 바꾼다.
    static final String LOCKED_SUBJECT_MESSAGE = "구독해야 자료를 볼 수 있습니다.";

    private final SubtopicEntryRepository entryRepository;
    private final LearningNoteRepository notes;

    // 소주제 진입과 동시에 조회해도 현재 장과 공개 목록은 같은 시점의 값이어야 한다.
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public LearningNoteResponse read(long memberId, long gameId, long documentId) {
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
        String current = subject.currentId().toString();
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
        // DOC-011 관계 조회 계약 확정 전에는 단원 순서만으로 연결을 추측하지 않는다.
        return new LearningNoteResponse(document, current, chapters, previousLinks(chapters, current, List.of()));
    }

    static List<Link> previousLinks(List<Chapter> chapters, String current, List<Link> candidates) {
        var currentChapter = chapters.stream().filter(c -> c.chapterId().equals(current)).findFirst();
        if (currentChapter.isEmpty()) {
            return List.of();
        }
        var previous = chapters.stream().filter(c -> c.no() < currentChapter.get().no())
                .map(Chapter::chapterId).collect(Collectors.toSet());
        return candidates.stream().filter(link -> previous.contains(link.chapterId())).distinct().toList();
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
                    .map(row -> new Source(document, location(row))).toList();
            // 근거가 없는 칸을 그대로 공개하거나 누락하지 않고, 노트 준비가 끝날 때까지 열람을 보류한다. (DOC-API-015, ERD 24)
            if (sources.isEmpty()) {
                throw new BusinessException(ErrorCode.DOCUMENT_PROCESSING);
            }
            return new Block(first.type(), first.content(), sources);
        }).toList();
        return new Chapter(rows.getFirst().chapterId().toString(), rows.getFirst().no(), blocks);
    }

    // AI-API-003과 동일하게 PDF 쪽, 텍스트 줄, 제목·문단 순으로 표시한다.
    private String location(BlockRow row) {
        if (row.page() != null) {
            return "p." + row.page();
        }
        String heading = row.heading() == null ? "" : row.heading().strip();
        String position = "";
        if (row.startLine() != null) {
            String end = row.endLine() == null || row.endLine().equals(row.startLine()) ? "" : "~" + row.endLine();
            position = row.startLine() + end + "줄";
        } else if (row.paragraph() != null) {
            position = row.paragraph() + "문단";
        }
        if (heading.isEmpty() && position.isEmpty()) {
            return "원문 위치 " + row.locatorId();
        }
        if (heading.isEmpty()) {
            return position;
        }
        return position.isEmpty() ? heading : heading + " · " + position;
    }
}
