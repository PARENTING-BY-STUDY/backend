package com.parentingbystudy.backend.document.service;

import com.parentingbystudy.backend.document.entity.MemberMaterial;
import com.parentingbystudy.backend.learning.content.service.NoteArchiveService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 같은 자료 재등록 시 기존 과목 복원 (DOC-API-011, DOC-API-012)
@Service
@RequiredArgsConstructor
public class DocumentRestoreService {

    private final NoteArchiveService noteArchiveService;

    // 기존 과목 복원, 보관 노트 목록에서 제거 (회원 잠금과 한도 확인 후 호출)
    @Transactional(propagation = Propagation.MANDATORY)
    public void restore(MemberMaterial material) {
        material.restore();
        noteArchiveService.restore(material.getMaterialId());
    }
}
