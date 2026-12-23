package com.parentingbystudy.backend.schedule.service;

import com.parentingbystudy.backend.schedule.repository.ScheduleActionSlotRepository;
import com.parentingbystudy.backend.schedule.repository.ScheduleActionSlotRepository.QuizSlotUsage;
import com.parentingbystudy.backend.schedule.repository.ScheduleSubjectProgressRepository;
import com.parentingbystudy.backend.schedule.repository.ScheduleSubjectProgressRepository.CurrentSubject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ScheduleSubtopicUsageServiceTest {

    private static final long MEMBER_ID = 9601L;
    private static final long GAME_ID = 9701L;
    private static final long PROGRESS_ID = 9911L;
    private static final long CURRENT_SUBTOPIC_ID = 9822L;

    private final ScheduleActionSlotRepository repository =
            mock(ScheduleActionSlotRepository.class);

    private final ScheduleSubjectProgressRepository subjectRepository =
            mock(ScheduleSubjectProgressRepository.class);

    private final ScheduleSubtopicUsageService service =
            new ScheduleSubtopicUsageService(repository, subjectRepository);

    @ParameterizedTest
    @CsvSource({
            "5, false",
            "6, true",
            "7, true"
    })
    void checksQuizSlotLimit(long completedCount, boolean expected) {

        when(repository.findCompletedQuizUsage(GAME_ID))
                .thenReturn(List.of(
                        usage(PROGRESS_ID, CURRENT_SUBTOPIC_ID, completedCount)));

        // 현재 소주제의 완료 칸 수가 6개 이상인지 판정한다.
        assertThat(service.hasReachedQuizSlotLimit(
                GAME_ID, PROGRESS_ID, CURRENT_SUBTOPIC_ID))
                .isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
            "1, false",
            "6, true"
    })
    void excludesPreviousSubtopicUsage(
            long currentCount, boolean expected) {

        when(repository.findCompletedQuizUsage(GAME_ID))
                .thenReturn(List.of(
                        usage(PROGRESS_ID, 9821L, 6L),
                        usage(PROGRESS_ID, CURRENT_SUBTOPIC_ID, currentCount)));

        // 이전 소주제의 완료 기록을 현재 소주제에 합산하지 않는다.
        assertThat(service.hasReachedQuizSlotLimit(
                GAME_ID, PROGRESS_ID, CURRENT_SUBTOPIC_ID))
                .isEqualTo(expected);
    }

    @Test
    void excludesAnotherSubjectUsage() {

        when(repository.findCompletedQuizUsage(GAME_ID))
                .thenReturn(List.of(
                        usage(9916L, 9825L, 6L),
                        usage(PROGRESS_ID, CURRENT_SUBTOPIC_ID, 2L)));

        // 다른 과목에서 6칸을 완료해도 현재 과목에는 영향을 주지 않는다.
        assertThat(service.hasReachedQuizSlotLimit(
                GAME_ID, PROGRESS_ID, CURRENT_SUBTOPIC_ID))
                .isFalse();
    }

    @Test
    void returnsFalseWhenNoCompletedQuizUsageExists() {

        when(repository.findCompletedQuizUsage(GAME_ID))
                .thenReturn(List.of());

        assertThat(service.hasReachedQuizSlotLimit(
                GAME_ID, PROGRESS_ID, CURRENT_SUBTOPIC_ID))
                .isFalse();
    }

    @Test
    void findsSubjectsThatReachedQuizSlotLimit() {

        CurrentSubject subjectAtFive =
                currentSubject(9901L, 9911L, 9821L, 9822L);

        CurrentSubject subjectAtSix =
                currentSubject(9906L, 9916L, 9825L, 9826L);

        CurrentSubject subjectAtSeven =
                currentSubject(9902L, 9912L, 9830L, 9831L);

        when(repository.findCompletedQuizUsage(GAME_ID))
                .thenReturn(List.of(
                        usage(9911L, 9821L, 5L),
                        usage(9916L, 9825L, 6L),
                        usage(9912L, 9830L, 7L)));

        when(subjectRepository.findCurrentSubjectsForUpdate(MEMBER_ID))
                .thenReturn(List.of(
                        subjectAtFive, subjectAtSix, subjectAtSeven));

        // 6칸 이상을 완료한 과목만 강제 전환 대상으로 판정한다.
        assertThat(service.findQuizLimitReachedSubjects(MEMBER_ID, GAME_ID))
                .containsExactly(subjectAtSix, subjectAtSeven);
    }

    @Test
    void excludesPreviousSubtopicFromTransitionTargets() {

        CurrentSubject subject =
                currentSubject(9901L, PROGRESS_ID, CURRENT_SUBTOPIC_ID, 9823L);

        when(repository.findCompletedQuizUsage(GAME_ID))
                .thenReturn(List.of(
                        usage(PROGRESS_ID, 9821L, 6L),
                        usage(PROGRESS_ID, CURRENT_SUBTOPIC_ID, 5L)));

        when(subjectRepository.findCurrentSubjectsForUpdate(MEMBER_ID))
                .thenReturn(List.of(subject));

        // 이미 전환한 이전 소주제의 기록은 다시 전환에 사용하지 않는다.
        assertThat(service.findQuizLimitReachedSubjects(MEMBER_ID, GAME_ID))
                .isEmpty();
    }

    @Test
    void excludesSubjectsOutsideCurrentSubjectList() {

        CurrentSubject activeSubject =
                currentSubject(9901L, PROGRESS_ID, CURRENT_SUBTOPIC_ID, 9823L);

        when(repository.findCompletedQuizUsage(GAME_ID))
                .thenReturn(List.of(
                        usage(9913L, 9823L, 6L),
                        usage(PROGRESS_ID, CURRENT_SUBTOPIC_ID, 2L)));

        when(subjectRepository.findCurrentSubjectsForUpdate(MEMBER_ID))
                .thenReturn(List.of(activeSubject));

        // 현재 학습 대상 목록에 없는 과목은 제외한다.
        assertThat(service.findQuizLimitReachedSubjects(MEMBER_ID, GAME_ID))
                .isEmpty();
    }

    @Test
    void includesLastSubtopicWhenQuizSlotLimitIsReached() {

        CurrentSubject lastSubject =
                currentSubject(9901L, PROGRESS_ID, CURRENT_SUBTOPIC_ID, null);

        when(repository.findCompletedQuizUsage(GAME_ID))
                .thenReturn(List.of(
                        usage(PROGRESS_ID, CURRENT_SUBTOPIC_ID, 6L)));

        when(subjectRepository.findCurrentSubjectsForUpdate(MEMBER_ID))
                .thenReturn(List.of(lastSubject));

        // 다음 소주제가 없어도 이후 학습 대기 판정을 위해 대상에 포함한다.
        assertThat(service.findQuizLimitReachedSubjects(MEMBER_ID, GAME_ID))
                .containsExactly(lastSubject);
    }

    private QuizSlotUsage usage(
            long progressId, long subtopicId, long completedCount) {

        return new QuizSlotUsage() {

            @Override
            public Long getProgressId() {
                return progressId;
            }

            @Override
            public Long getSubtopicId() {
                return subtopicId;
            }

            @Override
            public Long getCompletedSlotCount() {
                return completedCount;
            }
        };
    }

    private CurrentSubject currentSubject(
            long documentId,
            long progressId,
            long currentSubtopicId,
            Long nextSubtopicId) {

        return new CurrentSubject() {

            @Override
            public Long getDocumentId() {
                return documentId;
            }

            @Override
            public Long getProgressId() {
                return progressId;
            }

            @Override
            public Long getCurrentSubtopicId() {
                return currentSubtopicId;
            }

            @Override
            public Long getNextSubtopicId() {
                return nextSubtopicId;
            }
        };
    }
}