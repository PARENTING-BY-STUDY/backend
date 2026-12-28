package com.parentingbystudy.backend.learning.content.service;

import com.parentingbystudy.backend.learning.content.dto.response.ArchivedNoteListResponse;
import com.parentingbystudy.backend.learning.content.dto.response.ArchivedNoteListResponse.Note;
import com.parentingbystudy.backend.learning.content.repository.ArchivedNoteListRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ArchivedNoteListService {

    private final ArchivedNoteListRepository repository;

    // 보관된 노트는 자료 보관 한도에 세지 않으므로 개수 제한이나 구독 여부를 확인하지 않는다. (DOC-API-007)
    @Transactional(readOnly = true)
    public ArchivedNoteListResponse getArchivedNotes(long memberId) {
        // DB에서 읽은 줄을 응답 모양으로 하나씩 바꾼다. ID는 다른 API처럼 문자열로 보낸다.
        // 보관 이유는 DB에 저장된 값이 명세의 archivedFrom 값과 같아서 그대로 내보낸다.
        List<Note> notes = repository.findArchivedNotes(memberId).stream()
                .map(row -> new Note(row.archivedNoteId().toString(), row.subject(),
                        row.chapterCount(), row.archiveReason()))
                .toList();
        return new ArchivedNoteListResponse(notes);
    }
}
