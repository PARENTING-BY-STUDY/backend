package com.parentingbystudy.backend.learning.content.service;

import com.parentingbystudy.backend.document.service.CurriculumAttemptService;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.learning.content.repository.CurriculumRepository;
import com.parentingbystudy.backend.learning.content.service.CurriculumPlan.Subtopic;
import com.parentingbystudy.backend.learning.content.service.CurriculumSource.Prerequisite;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

// 소주제 구성·저장 후 커리큘럼 시도 종료 (DOC-API-013)
// AI 조회는 호출 전에 끝낸다 (커넥션 점유 방지)
@Slf4j
@Service
@RequiredArgsConstructor
public class CurriculumSaveService {

    private final CurriculumRepository curriculums;
    private final CurriculumAttemptService attemptService;

    // 저장 → 완료 → 콘텐츠 생성 예약 (한 트랜잭션)
    @Transactional
    public void save(long attemptId, CurriculumSource source) {
        long sourceId = attemptService.findSourceId(attemptId);

        // 이미 저장됨 → 그대로 완료
        if (curriculums.existsBySourceId(sourceId)) {
            log.warn("커리큘럼 저장 생략, 기존 소주제 사용. sourceId={}, attemptId={}", sourceId, attemptId);
            attemptService.complete(attemptId);
            return;
        }

        // 개념 없음 → 실패
        CurriculumPlan plan = CurriculumPlanner.plan(source);
        if (plan.subtopics().isEmpty()) {
            attemptService.fail(attemptId, ErrorCode.AI_INPUT_UNPROCESSABLE.name(), "소주제를 구성할 개념이 없습니다.");
            return;
        }

        List<Subtopic> subtopics = plan.subtopics();
        for (int i = 0; i < subtopics.size(); i++) {
            Subtopic subtopic = subtopics.get(i);
            curriculums.insertSubtopic(sourceId, i + 1, subtopic.title(), subtopic.conceptKeys());
        }

        // 단원에 없는 개념 → 경고만 (009 검사를 빠져나온 경우)
        // 개념 key에는 개념 이름이 들어 있어 로그에는 개수만 남긴다.
        List<String> missing = CurriculumPlanner.findMissingConcepts(plan, source);
        if (!missing.isEmpty()) {
            log.warn("커리큘럼 개념 누락, 단원 미배정. sourceId={}, attemptId={}, count={}",
                    sourceId, attemptId, missing.size());
        }

        // 순서를 못 지킨 선행 관계 → 경고만
        List<Prerequisite> violations = CurriculumPlanner.findViolations(plan, source.prerequisites());
        if (!violations.isEmpty()) {
            log.warn("커리큘럼 선행 관계 위반, 원문 순서로 유지. sourceId={}, attemptId={}, count={}",
                    sourceId, attemptId, violations.size());
        }

        attemptService.complete(attemptId);
    }
}

