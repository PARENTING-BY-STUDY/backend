package com.parentingbystudy.backend.learning.content.service;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import com.parentingbystudy.backend.learning.content.dto.response.ArchivedNoteDetailResponse;
import com.parentingbystudy.backend.learning.content.dto.response.ArchivedNoteDetailResponse.Block;
import com.parentingbystudy.backend.learning.content.dto.response.ArchivedNoteDetailResponse.Chapter;
import com.parentingbystudy.backend.learning.content.dto.response.ArchivedNoteDetailResponse.Source;
import com.parentingbystudy.backend.learning.content.repository.ArchivedNoteDetailRepository;
import com.parentingbystudy.backend.learning.content.repository.ArchivedNoteDetailRepository.ArchivedBlockRow;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ArchivedNoteDetailService {

    private final ArchivedNoteDetailRepository repository;
    private final ResourceAccessService resourceAccessService;

    // 과목 이름과 장을 두 번에 나눠 읽는다. 그 사이에 노트가 삭제되어도 내용이 섞이지 않도록 같은 시점의 값을 읽는다.
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ArchivedNoteDetailResponse read(long memberId, long archivedNoteId) {
        // 1. 본인의 보관 노트인지 확인한다. 없거나 삭제했으면 404, 다른 회원의 노트면 403이다.
        resourceAccessService.requireArchivedNote(memberId, archivedNoteId);
        var subject = repository.findSubject(memberId, archivedNoteId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ARCHIVED_NOTE_NOT_FOUND));

        // 2. 조회한 줄을 장별로 묶는다. 묶어도 조회한 순서(장 순서, 칸 순서)는 그대로 유지된다.
        String documentId = subject.documentId().toString();
        List<Chapter> chapters = group(repository.findBlocks(archivedNoteId), ArchivedBlockRow::chapterId).stream()
                .map(rows -> toChapter(documentId, rows))
                .toList();
        return new ArchivedNoteDetailResponse(Long.toString(archivedNoteId), subject.subject(), chapters);
    }

    // 한 장에 속한 줄을 칸별로 다시 묶어 응답의 장 하나로 만든다.
    private Chapter toChapter(String documentId, List<ArchivedBlockRow> rows) {
        ArchivedBlockRow first = rows.getFirst();
        // 보관된 장에는 칸이 있어야 한다. 없으면 데이터가 손상된 것이므로 빈 장을 정상처럼 보여 주지 않는다.
        if (first.blockId() == null) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }
        List<Block> blocks = group(rows, ArchivedBlockRow::blockId).stream()
                .map(blockRows -> toBlock(documentId, blockRows))
                .toList();
        return new Chapter(first.chapterId().toString(), first.no(), first.title(), blocks);
    }

    // 한 칸에 속한 줄(근거마다 한 줄)을 응답의 칸 하나로 만든다.
    private Block toBlock(String documentId, List<ArchivedBlockRow> rows) {
        ArchivedBlockRow first = rows.getFirst();
        List<Source> sources = rows.stream()
                .filter(row -> row.locatorId() != null)
                // 원문 위치와 그 근거 문장을 한 쌍으로 담는다. 근거가 여러 개여도 서로 바뀌지 않는다.
                .map(row -> new Source(documentId, location(row), row.evidenceExcerpt()))
                .toList();
        // 본문이나 근거가 없는 칸도 손상된 데이터다. 딸의 정리 노트처럼 일부를 몰래 빼고 보여 주지 않는다. (DOC-API-015)
        // 보관된 노트는 더 준비될 일이 없으므로 "준비 중"이 아니라 서버 오류로 알린다.
        if (first.content() == null || first.content().isBlank() || sources.isEmpty()) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }
        return new Block(first.type(), first.content(), sources);
    }

    // 원문 위치를 화면용 글자로 바꾼다. 예: p.3, 7~9줄
    private String location(ArchivedBlockRow row) {
        return SourceLocationFormatter.format(row.locatorId(), row.page(), row.startLine(), row.endLine(),
                row.heading(), row.paragraph());
    }

    // 같은 번호를 가진 줄끼리 묶는다. LinkedHashMap은 넣은 순서를 기억하므로 조회 순서가 바뀌지 않는다.
    private static Collection<List<ArchivedBlockRow>> group(List<ArchivedBlockRow> rows, Function<ArchivedBlockRow, Long> key) {
        return rows.stream()
                .collect(Collectors.groupingBy(key, LinkedHashMap::new, Collectors.toList()))
                .values();
    }
}
