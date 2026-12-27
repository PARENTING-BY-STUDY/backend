package com.parentingbystudy.backend.daughter.core.service;

import com.parentingbystudy.backend.activity.core.entity.ActivityType;
import com.parentingbystudy.backend.daughter.core.dto.response.DaughterMainResponse;
import com.parentingbystudy.backend.daughter.core.dto.response.DaughterMainResponse.DaughterInfo;
import com.parentingbystudy.backend.daughter.core.dto.response.DaughterMainResponse.Ending;
import com.parentingbystudy.backend.daughter.core.dto.response.DaughterMainResponse.Progress;
import com.parentingbystudy.backend.daughter.core.dto.response.DaughterMainResponse.ResumeCandidate;
import com.parentingbystudy.backend.daughter.core.dto.response.DaughterMainResponse.Schedule;
import com.parentingbystudy.backend.daughter.core.dto.response.DaughterMainResponse.Slot;
import com.parentingbystudy.backend.daughter.core.dto.response.DaughterMainResponse.Stats;
import com.parentingbystudy.backend.daughter.core.dto.response.DaughterMainResponse.Subject;
import com.parentingbystudy.backend.daughter.core.entity.Daughter;
import com.parentingbystudy.backend.daughter.core.entity.DaughterLifecycleState;
import com.parentingbystudy.backend.daughter.core.repository.DaughterMainQueryRepository;
import com.parentingbystudy.backend.daughter.core.repository.DaughterMainQueryRepository.MonthPlanRow;
import com.parentingbystudy.backend.daughter.core.repository.DaughterMainQueryRepository.SubjectRow;
import com.parentingbystudy.backend.daughter.core.repository.DaughterRepository;
import com.parentingbystudy.backend.document.dto.response.DocumentListResponse.Document;
import com.parentingbystudy.backend.document.dto.response.DocumentProcessingStatusResponse.Status;
import com.parentingbystudy.backend.document.service.DocumentListService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.member.entity.Member;
import com.parentingbystudy.backend.member.repository.MemberRepository;
import com.parentingbystudy.backend.relationship.entity.EmotionAssessment;
import com.parentingbystudy.backend.relationship.entity.EmotionCode;
import com.parentingbystudy.backend.relationship.repository.EmotionAssessmentRepository;
import com.parentingbystudy.backend.schedule.entity.MonthPlanState;
import com.parentingbystudy.backend.schedule.service.ScheduleSubtopicUsageService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class DaughterMainService {

    private final ScheduleSubtopicUsageService subtopicUsageService;

    private static final int FESTIVAL_MONTH = 10;
    private static final int ADVANCE_SLOT_COUNT = 3;

    private final DaughterRepository daughterRepository;
    private final MemberRepository memberRepository;
    private final EmotionAssessmentRepository emotionAssessmentRepository;
    private final DocumentListService documentListService;
    private final DaughterMainQueryRepository mainQueryRepository;

    // 월 전환이나 채점이 동시에 일어나도 한 시점의 저장된 정보를 반환한다. (CHR-API-003)
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public DaughterMainResponse getMain(long memberId, long gameId) {
        Daughter daughter = daughterRepository.findById(gameId)
                .orElseThrow(() -> new BusinessException(ErrorCode.GAME_NOT_FOUND));
        if (daughter.getMemberId() != memberId) {
            throw new BusinessException(ErrorCode.GAME_ACCESS_DENIED);
        }

        Member member = memberRepository.findById(memberId)
                .orElseThrow(() -> new BusinessException(ErrorCode.AUTH_TOKEN_INVALID));
        EmotionCode emotion = emotionAssessmentRepository
                .findFirstByDaughterIdOrderByAssessedAtDescEmotionAssessmentIdDesc(gameId)
                .map(EmotionAssessment::getEmotionCode)
                .orElse(EmotionCode.NEUTRAL);

        Optional<MonthPlanRow> monthPlan = mainQueryRepository.findMonthPlan(
                gameId, daughter.getCurrentGameYear(), daughter.getCurrentGameMonth());
        boolean waiting = monthPlan.filter(plan -> plan.state() == MonthPlanState.WAITING_FOR_SUBTOPIC)
                .isPresent();

        // 문서 목록의 처리 상태 판정(DOC-API-001, DOC-API-017)을 그대로 사용한다.
        Map<String, Document> documents = documentListService.getDocuments(memberId).documents().stream()
                .collect(Collectors.toMap(Document::documentId, Function.identity()));
        List<SubjectRow> rows = mainQueryRepository.findSubjects(memberId, gameId);
        List<Subject> subjects = rows.stream()
                .map(row -> toSubject(row, documents.get(Long.toString(row.documentId()))))
                .toList();
        boolean waitingForNextSubtopic = waiting && rows.stream()
                .anyMatch(row -> isWaitingForNextSubtopic(gameId, row, documents.get(Long.toString(row.documentId()))));
        List<ResumeCandidate> candidates = waiting
                ? rows.stream()
                .filter(row -> isResumeCandidate(row, documents.get(Long.toString(row.documentId()))))
                .map(row -> toResumeCandidate(row, documents.get(Long.toString(row.documentId()))))
                .toList()
                : List.of();

        Ending ending = mainQueryRepository.findEnding(gameId)
                .map(row -> new Ending(Long.toString(row.endingId()), row.job(), row.grade()))
                .orElse(null);

        return new DaughterMainResponse(
                Long.toString(gameId), daughter.getCurrentGameYear(), daughter.getCurrentGameMonth(),
                new DaughterInfo(daughter.getName(), daughter.getAge(), daughter.getAppearanceStage()),
                new Stats(daughter.getAffection(), daughter.getKnowledge(), daughter.getLogic(),
                        daughter.getAgility(), daughter.getSensitivity(), daughter.getStress()),
                member.getGoldBalance(), emotion, member.isSubtopicAutoEnabled() ? "AUTO" : "SELF",
                getSchedule(daughter.getCurrentGameMonth(), monthPlan), waiting, waitingForNextSubtopic,
                candidates, subjects,
                daughter.getLifecycleState() == DaughterLifecycleState.RUNAWAY, ending);
    }

    private Schedule getSchedule(int month, Optional<MonthPlanRow> monthPlan) {
        if (month == FESTIVAL_MONTH || monthPlan.isEmpty()) {
            return null;
        }
        List<Slot> slots = mainQueryRepository.findSlots(monthPlan.get().monthPlanId()).stream()
                .map(row -> new Slot(Long.toString(row.slotId()), row.position(), toApiActivityType(row.activityType()),
                        toId(row.documentId()), row.status()))
                .toList();
        return slots.isEmpty() ? null : new Schedule(slots);
    }

    // SCH-API-001의 편성 응답과 동일한 활동 유형으로 반환한다.
    private String toApiActivityType(ActivityType activityType) {
        return switch (activityType) {
            case TIMED_OX -> "TRUE_FALSE";
            case WRITTEN_ANSWER -> "SUBJECTIVE";
            default -> activityType.name();
        };
    }

    private Subject toSubject(SubjectRow row, Document document) {
        boolean learnable = document.status() == Status.READY && !document.locked()
                && !row.subjectCompleted() && row.currentSubtopicId() != null;
        boolean advanceEligible = learnable
                && (row.completedSlots() >= ADVANCE_SLOT_COUNT || row.passedQuiz());

        return new Subject(document.documentId(), document.status(),
                new Progress(toId(row.currentSubtopicId()), row.completed(), row.total(),
                        advanceEligible, learnable && row.nextAvailable()));
    }

    // 첫 소주제 재개 후보와 구분해 6칸 전환이 보류된 과목을 확인한다. (SCH-API-002)
    private boolean isWaitingForNextSubtopic(long gameId, SubjectRow row, Document document) {
        if (document.locked() || document.status() == Status.FAILED || row.subjectCompleted()
                || row.progressId() == null || row.currentSubtopicId() == null) {
            return false;
        }
        // 자료 생성 중에는 다음 장이 아직 등록되지 않았을 수 있다.
        return (document.status() != Status.READY || row.nextUnprepared())
                && subtopicUsageService.hasReachedQuizSlotLimit(gameId, row.progressId(), row.currentSubtopicId());
    }

    // DOC-API-014의 직접 재개 조건에 맞춰 아직 학습하지 않은 과목의 첫 소주제만 후보로 제공한다.
    private boolean isResumeCandidate(SubjectRow row, Document document) {
        if (document.status() == Status.FAILED || document.locked() || row.subjectCompleted() || row.studied()
                || (row.currentSubtopicId() != null
                    && !Objects.equals(row.currentSubtopicId(), row.firstSubtopicId()))) {
            return false;
        }
        return document.status() != Status.READY
                || (row.progressId() != null && row.firstSubtopicId() != null && row.firstPrepared());
    }

    private ResumeCandidate toResumeCandidate(SubjectRow row, Document document) {
        boolean prepared = document.status() == Status.READY;
        return new ResumeCandidate(document.documentId(), document.title(), document.status(),
                prepared ? toId(row.firstSubtopicId()) : null,
                prepared ? row.firstSubtopicTitle() : null);
    }

    private String toId(Long id) {
        return id == null ? null : id.toString();
    }
}
