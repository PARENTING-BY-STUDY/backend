package com.parentingbystudy.backend.learning.progress.service;

import com.parentingbystudy.backend.learning.progress.repository.SubjectProgressRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 과목별 학습 진도 관리 (DOC-API-012, DOC-API-013)
@Service
@RequiredArgsConstructor
public class SubjectProgressService {

    private final SubjectProgressRepository progresses;

    // 과목 추가 시 진도 생성. 실패 시 과목 저장도 롤백
    @Transactional
    public void createProgress(long materialId) {
        progresses.createIfAbsent(materialId);
    }
}
