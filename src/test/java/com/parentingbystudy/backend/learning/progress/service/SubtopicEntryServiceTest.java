package com.parentingbystudy.backend.learning.progress.service;

import com.parentingbystudy.backend.daughter.core.entity.DaughterLifecycleState;
import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.daughter.core.service.DaughterService.DaughterState;
import com.parentingbystudy.backend.learning.progress.dto.response.SubtopicEntryResponse;
import com.parentingbystudy.backend.learning.progress.repository.SubtopicEntryRepository;
import com.parentingbystudy.backend.learning.progress.repository.SubtopicEntryRepository.Target;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyRepository;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import com.parentingbystudy.backend.schedule.entity.MonthPlan;
import com.parentingbystudy.backend.schedule.entity.MonthPlanState;
import com.parentingbystudy.backend.schedule.repository.MonthPlanRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SubtopicEntryServiceTest {

    private final SubtopicEntryRepository repository = mock(SubtopicEntryRepository.class);
    private final DaughterService daughters = mock(DaughterService.class);
    private final MonthPlanRepository monthPlans = mock(MonthPlanRepository.class);
    private final MonthPlan plan = mock(MonthPlan.class);
    private final UUID requestId = UUID.randomUUID();
    private final String key = requestId.toString();
    private final IdempotencyRepository records = mock(IdempotencyRepository.class);
    private final JsonMapper mapper = JsonMapper.builder().build();
    private final EntryIdempotency entries = new EntryIdempotency(new IdempotencyService(
            records, mapper, Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)), mapper);
    private final SubtopicEntryService service = new SubtopicEntryService(repository, entries, daughters, monthPlans);

    @BeforeEach
    void allowRequest() {
        when(records.tryLock(1, requestId)).thenReturn(true);
    }

    // 공통 서비스가 실제로 저장한 JSON을 다음 요청 때 다시 읽도록 DB 동작만 흉내 낸다.
    private void replaySavedRecord() {
        var record = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(records).save(eq(1L), eq(requestId), record.capture());
        when(records.find(1, requestId)).thenReturn(Optional.of(record.getValue()));
    }

    private void givenTarget(Target target) {
        when(repository.ownsGame(1, 2)).thenReturn(true);
        when(repository.lockTarget(1, 3)).thenReturn(Optional.of(target));
    }

    private void givenPlan(MonthPlanState state) {
        when(daughters.getDaughterForUpdate(1, 2))
                .thenReturn(new DaughterState((short) 1, (short) 5, DaughterLifecycleState.RAISING, (short) 0));
        when(repository.findMonthPlanId(2, (short) 1, (short) 5)).thenReturn(Optional.of(7L));
        when(monthPlans.findByMonthPlanIdForUpdate(7L)).thenReturn(Optional.of(plan));
        when(plan.getPlanState()).thenReturn(state);
    }

    @Test
    void firstEntryOpensChapterWithoutReleasingWait() {
        givenTarget(new Target(4, true, null, false, true));
        when(repository.unlock(4, 3)).thenReturn(true);

        assertEquals(new SubtopicEntryResponse("3", "3", true, false), service.enter(1, 2, 3, false, key));
        verify(repository).selectSubtopic(4, 3);
        verifyNoInteractions(daughters, monthPlans);
    }

    @Test
    void reentryDoesNotChangeProgress() {
        givenTarget(new Target(4, true, 3L, false, false));
        when(repository.unlock(4, 3)).thenReturn(false);

        assertEquals(new SubtopicEntryResponse("3", "3", false, false), service.enter(1, 2, 3, false, key));
        verify(repository, never()).selectSubtopic(anyLong(), anyLong());
        verifyNoInteractions(daughters, monthPlans);
    }

    @Test
    void reviewingEarlierChapterDoesNotRewindProgress() {
        givenTarget(new Target(4, true, 5L, false, true));
        when(repository.isUnlocked(4, 3)).thenReturn(true);

        assertEquals(new SubtopicEntryResponse("3", "3", false, false), service.enter(1, 2, 3, false, key));
        verify(repository, never()).unlock(anyLong(), anyLong());
        verify(repository, never()).selectSubtopic(anyLong(), anyLong());
        verifyNoInteractions(daughters, monthPlans);
    }

    @Test
    void resumeCanSelectAnAlreadyOpenChapter() {
        givenPlan(MonthPlanState.WAITING_FOR_SUBTOPIC);
        givenTarget(new Target(4, true, 3L, false, true));
        when(repository.unlock(4, 3)).thenReturn(false);

        assertEquals(new SubtopicEntryResponse("3", "3", false, true), service.enter(1, 2, 3, true, key));
        verify(plan).resumeIfWaiting();
    }

    @Test
    void resumeLocksDaughterAndPlanBeforeProgress() {
        givenPlan(MonthPlanState.WAITING_FOR_SUBTOPIC);
        givenTarget(new Target(4, true, null, false, true));

        service.enter(1, 2, 3, true, key);
        var order = inOrder(daughters, monthPlans, repository);
        order.verify(daughters).getDaughterForUpdate(1, 2);
        order.verify(monthPlans).findByMonthPlanIdForUpdate(7L);
        order.verify(repository).lockTarget(1, 3);
    }

    @Test
    void alreadyResumedDoesNotChangeChapterOrProgressEvenOnReplay() {
        givenPlan(MonthPlanState.PLANNING);
        givenTarget(new Target(4, true, 5L, false, false));
        var expected = new SubtopicEntryResponse("3", null, false, false);

        assertEquals(expected, service.enter(1, 2, 3, true, key));
        replaySavedRecord();
        assertEquals(expected, service.enter(1, 2, 3, true, key));
        verify(repository).lockTarget(1, 3);
        verify(plan, never()).resumeIfWaiting();
        verify(repository, never()).unlock(anyLong(), anyLong());
        verify(repository, never()).selectSubtopic(anyLong(), anyLong());
    }

    @Test
    void onlyFirstTopicOfUnstudiedSubjectCanReleaseWait() {
        givenPlan(MonthPlanState.WAITING_FOR_SUBTOPIC);
        // 순서대로 첫 소주제가 아닌 경우, 다른 소주제를 학습 중인 경우, 과목을 완료한 경우다.
        for (Target target : new Target[]{new Target(4, true, null, false, false),
                new Target(4, true, 5L, false, true), new Target(4, true, 3L, true, true)}) {
            givenTarget(target);
            assertRejected(service, true, ErrorCode.SUBTOPIC_NOT_FOUND);
        }
        givenTarget(new Target(4, true, 3L, false, true));
        when(repository.hasStudied(4)).thenReturn(true);
        assertRejected(service, true, ErrorCode.SUBTOPIC_NOT_FOUND);
        verify(plan, never()).resumeIfWaiting();
    }

    @Test
    void anotherMembersGameIsRejectedBeforeLookingUpMaterial() {
        assertRejected(service, false, ErrorCode.GAME_ACCESS_DENIED);
        verify(repository, never()).lockTarget(anyLong(), anyLong());
    }

    @Test
    void unavailableMaterialIsHidden() {
        when(repository.ownsGame(1, 2)).thenReturn(true);
        assertRejected(service, false, ErrorCode.SUBTOPIC_NOT_FOUND);
    }

    @Test
    void unfinishedNoteCannotReleaseWait() {
        givenPlan(MonthPlanState.WAITING_FOR_SUBTOPIC);
        givenTarget(new Target(4, false, null, false, true));
        assertRejected(service, true, ErrorCode.DOCUMENT_PROCESSING);
        verify(plan, never()).resumeIfWaiting();
    }

    @Test
    void ordinaryEntryCannotSkipAhead() {
        givenTarget(new Target(4, true, null, false, false));
        assertRejected(service, false, ErrorCode.SUBTOPIC_NOT_FOUND);
    }

    @Test
    void replayReturnsOriginalResponseWithoutRepeatingResume() {
        givenPlan(MonthPlanState.WAITING_FOR_SUBTOPIC);
        givenTarget(new Target(4, true, null, false, true));
        when(repository.unlock(4, 3)).thenReturn(true);
        var original = service.enter(1, 2, 3, true, key);
        replaySavedRecord();

        assertTrue(original.newlyAdded());
        assertEquals(original, service.enter(1, 2, 3, true, key));
        verify(plan).resumeIfWaiting();
        verify(repository).unlock(4, 3);
        verify(repository).selectSubtopic(4, 3);
        verify(records).save(eq(1L), eq(requestId), anyString());
    }

    @Test
    void sameKeyCannotChangeResumeOrTarget() {
        givenTarget(new Target(4, true, null, false, true));
        service.enter(1, 2, 3, false, key);
        replaySavedRecord();

        assertEquals(ErrorCode.IDEMPOTENCY_KEY_REUSED, assertThrows(BusinessException.class,
                () -> service.enter(1, 2, 3, true, key)).getErrorCode());
        assertEquals(ErrorCode.IDEMPOTENCY_KEY_REUSED, assertThrows(BusinessException.class,
                () -> service.enter(1, 2, 6, false, key)).getErrorCode());
        verifyNoInteractions(daughters, monthPlans);
        verify(repository).unlock(anyLong(), anyLong());
    }

    @Test
    void concurrentRequestCannotChangeProgress() {
        when(records.tryLock(1, requestId)).thenReturn(false);
        assertRejected(service, false, ErrorCode.IDEMPOTENCY_KEY_REUSED);
        verifyNoInteractions(repository);
    }

    @Test
    void missingOrMalformedKeyCannotStartEntry() {
        for (String header : new String[]{null, "1-1-1-1-1"}) {
            assertEquals(ErrorCode.INVALID_INPUT, assertThrows(BusinessException.class,
                    () -> service.enter(1, 2, 3, false, header)).getErrorCode());
        }
        verifyNoInteractions(repository, records);
    }

    @Test
    void failedEntryCanRetryWithSameKey() {
        givenTarget(new Target(4, false, null, false, true));
        assertRejected(service, false, ErrorCode.DOCUMENT_PROCESSING);
        verify(records, never()).save(anyLong(), any(), anyString());

        givenTarget(new Target(4, true, null, false, true));
        when(repository.unlock(4, 3)).thenReturn(true);
        assertTrue(service.enter(1, 2, 3, false, key).newlyAdded());
        verify(records).save(eq(1L), eq(requestId), anyString());
    }

    private void assertRejected(SubtopicEntryService subject, boolean resume, ErrorCode code) {
        var error = assertThrows(BusinessException.class, () -> subject.enter(1, 2, 3, resume, key));
        assertEquals(code, error.getErrorCode());
        verify(repository, never()).unlock(anyLong(), anyLong());
        verify(repository, never()).selectSubtopic(anyLong(), anyLong());
    }
}
