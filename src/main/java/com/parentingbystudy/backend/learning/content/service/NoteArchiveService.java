package com.parentingbystudy.backend.learning.content.service;

import com.parentingbystudy.backend.learning.content.repository.NoteArchiveRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 과목 삭제·복원 시 정리 노트 보관 처리 (DOC-API-002)
@Service
@RequiredArgsConstructor
public class NoteArchiveService {

    // 보관 이유 (과목 삭제)
    private static final String SUBJECT_DELETED = "SUBJECT_DELETED";

    private final NoteArchiveRepository noteArchiveRepository;

    // 과목 삭제 시 정리 노트 보관
    @Transactional(propagation = Propagation.MANDATORY)
    public long archive(long materialId) {
        long archivedNoteId = noteArchiveRepository.saveNote(materialId, SUBJECT_DELETED);
        noteArchiveRepository.saveUnlockedChapters(archivedNoteId, materialId);
        return archivedNoteId;
    }

    // 과목 복원 시 보관 해제
    @Transactional(propagation = Propagation.MANDATORY)
    public void restore(long materialId) {
        noteArchiveRepository.deleteByMaterialId(materialId);
    }
}
