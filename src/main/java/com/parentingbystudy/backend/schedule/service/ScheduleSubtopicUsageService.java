package com.parentingbystudy.backend.schedule.service;

import com.parentingbystudy.backend.schedule.repository.ScheduleActionSlotRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.parentingbystudy.backend.schedule.repository.ScheduleActionSlotRepository.QuizSlotUsage;
import com.parentingbystudy.backend.schedule.repository.ScheduleSubjectProgressRepository;
import com.parentingbystudy.backend.schedule.repository.ScheduleSubjectProgressRepository.CurrentSubject;
import org.springframework.transaction.annotation.Propagation;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ScheduleSubtopicUsageService {

    private static final int QUIZ_SLOT_LIMIT = 6;

    private final ScheduleActionSlotRepository scheduleActionSlotRepository;
    private final ScheduleSubjectProgressRepository scheduleSubjectProgressRepository;

    /**
     * 해당 딸의 현재 과목·소주제에서 완료된 채점형
     * 퀴즈 행동칸이 6개 이상인지 판정한다. (SCH-API-002)
     */
    @Transactional(readOnly = true)
    public boolean hasReachedQuizSlotLimit(
            long daughterId, long progressId, long currentSubtopicId) {

        return matchesQuizSlotLimit(
                scheduleActionSlotRepository.findCompletedQuizUsage(daughterId),
                progressId, currentSubtopicId);
    }

    // 현재 소주제 중 6칸 강제 전환 대상을 조회한다. (SCH-API-002)
    @Transactional(propagation = Propagation.MANDATORY)
    public List<CurrentSubject> findQuizLimitReachedSubjects(
            long memberId, long daughterId) {

        List<QuizSlotUsage> usages =
                scheduleActionSlotRepository.findCompletedQuizUsage(daughterId);

        // 강제 전환할 이력이 없는 달에는 회원의 과목과 진도 행을 잠그지 않는다. (SCH-API-002)
        if (usages.stream().noneMatch(usage -> usage.getCompletedSlotCount() >= QUIZ_SLOT_LIMIT)) {
            return List.of();
        }

        return scheduleSubjectProgressRepository
                .findCurrentSubjectsForUpdate(memberId)
                .stream()
                .filter(subject -> matchesQuizSlotLimit(
                        usages,
                        subject.getProgressId(),
                        subject.getCurrentSubtopicId()))
                .toList();
    }

    private boolean matchesQuizSlotLimit(
            List<QuizSlotUsage> usages,
            long progressId, long currentSubtopicId) {

        return usages.stream()
                .anyMatch(usage ->
                        usage.getProgressId() == progressId
                                && usage.getSubtopicId() == currentSubtopicId
                                && usage.getCompletedSlotCount() >= QUIZ_SLOT_LIMIT);
    }
}