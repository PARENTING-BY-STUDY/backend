package com.parentingbystudy.backend.schedule.service;

import com.parentingbystudy.backend.daughter.core.entity.DaughterLifecycleState;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.ErrorResponse;
import com.parentingbystudy.backend.schedule.dto.request.MonthlyScheduleRequest;
import com.parentingbystudy.backend.schedule.dto.request.MonthlyScheduleRequest.SlotRequest;
import com.parentingbystudy.backend.schedule.repository.ScheduleGameRepository;
import com.parentingbystudy.backend.activity.core.entity.ActivityType;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import com.parentingbystudy.backend.schedule.repository.ScheduleSubjectRepository;
import com.parentingbystudy.backend.schedule.repository.ScheduleSubjectRepository.SubjectProgress;
import com.parentingbystudy.backend.activity.core.entity.ActionSlot;
import com.parentingbystudy.backend.activity.core.repository.ActionSlotRepository;
import com.parentingbystudy.backend.schedule.entity.MonthPlan;
import com.parentingbystudy.backend.schedule.repository.MonthPlanRepository;
import com.parentingbystudy.backend.activity.core.entity.ActionSlotStatus;
import com.parentingbystudy.backend.schedule.repository.ScheduleSubjectRepository.PlannedSubject;
import com.parentingbystudy.backend.schedule.entity.MonthPlanState;
import com.parentingbystudy.backend.schedule.dto.response.MonthlyScheduleResponse;
import com.parentingbystudy.backend.schedule.dto.response.MonthlyScheduleResponse.SlotResponse;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.JsonNode;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Optional;
import java.util.Objects;
import java.util.ArrayList;

@Service
@RequiredArgsConstructor
public class MonthlyScheduleService {

    private static final int FIRST_YEAR = 1;
    private static final int LAST_YEAR = 6;
    private static final int FIRST_MONTH = 1;
    private static final int LAST_MONTH = 12;
    private static final int FESTIVAL_MONTH = 10;
    private static final int SLOT_COUNT = 3;
    private static final int OBJECTIVE_QUESTION_COUNT = 3;
    private static final int SUBJECTIVE_QUESTION_COUNT = 1;
    private static final int FLASHCARD_COUNT = 3;

    private final ScheduleGameRepository scheduleGameRepository;
    private final ScheduleSubjectRepository scheduleSubjectRepository;
    private final ResourceAccessService resourceAccessService;
    private final MonthPlanRepository monthPlanRepository;
    private final ActionSlotRepository actionSlotRepository;
    private final IdempotencyService idempotencyService;

    private ScheduleGameRepository.GameState validateGame(
            long memberId, long gameId, int year, int month) {

        if (year < FIRST_YEAR || year > LAST_YEAR) {
            throw new BusinessException(
                    ErrorCode.SCHEDULE_INPUT_INVALID,
                    List.of(new ErrorResponse.FieldError(
                            "year", "연차는 1~6이어야 합니다.")));
        }

        if (month < FIRST_MONTH || month > LAST_MONTH) {
            throw new BusinessException(
                    ErrorCode.SCHEDULE_INPUT_INVALID,
                    List.of(new ErrorResponse.FieldError(
                            "month", "월은 1~12여야 합니다.")));
        }

        ScheduleGameRepository.GameState game = scheduleGameRepository.findByGameIdForUpdate(gameId)
                .orElseThrow(() ->
                        new BusinessException(ErrorCode.GAME_NOT_FOUND));

        if (game.memberId() != memberId) {
            throw new BusinessException(ErrorCode.GAME_ACCESS_DENIED);
        }

        if (game.lifecycleState() == DaughterLifecycleState.RUNAWAY) {
            throw new BusinessException(ErrorCode.DAUGHTER_RUNAWAY);
        }

        if (game.lifecycleState() == DaughterLifecycleState.ENDED
                || month == FESTIVAL_MONTH
                || game.year() != year
                || game.month() != month) {
            throw new BusinessException(ErrorCode.SCHEDULE_NOT_ALLOWED);
        }

        return game;
    }

    private List<SlotRequest> validateAndSortSlots(MonthlyScheduleRequest request) {
        if (request == null || request.slots() == null
                || request.slots().size() != SLOT_COUNT) {
            throw invalidInput("slots", "행동칸은 정확히 3개여야 합니다.");
        }

        Set<Integer> positions = new HashSet<>();

        for (int i = 0; i < request.slots().size(); i++) {
            SlotRequest slot = request.slots().get(i);

            if (slot == null || slot.position() == null
                    || slot.position() < 1 || slot.position() > SLOT_COUNT) {
                throw invalidInput("slots[" + i + "].position",
                        "순번은 1~3이어야 합니다.");
            }

            if (!positions.add(slot.position())) {
                throw invalidInput("slots[" + i + "].position",
                        "행동칸 순번은 중복될 수 없습니다.");
            }
        }

        return request.slots().stream()
                .sorted(Comparator.comparingInt(SlotRequest::position))
                .toList();
    }

    private BusinessException invalidInput(String field, String reason) {
        return new BusinessException(
                ErrorCode.SCHEDULE_INPUT_INVALID,
                List.of(new ErrorResponse.FieldError(field, reason)));
    }

    private ActivityType toActivityType(String activityType) {
        if (activityType == null || activityType.isBlank()) {
            throw invalidInput("activityType", "활동 유형을 입력해 주세요.");
        }

        return switch (activityType) {
            case "FLASHCARD" -> ActivityType.FLASHCARD;
            case "TRUE_FALSE" -> ActivityType.TIMED_OX;
            case "MULTIPLE_CHOICE" -> ActivityType.MULTIPLE_CHOICE;
            case "SUBJECTIVE" -> ActivityType.WRITTEN_ANSWER;
            case "REST" -> ActivityType.REST;
            default -> throw invalidInput("activityType",
                    "올바르지 않은 활동 유형입니다.");
        };
    }

    private Long validateDocumentId(String documentId, ActivityType activityType) {
        if (activityType == ActivityType.REST) {
            if (documentId != null) {
                throw invalidInput("documentId",
                        "휴식 행동칸에는 과목을 지정할 수 없습니다.");
            }

            return null;
        }

        if (documentId == null || documentId.isBlank()) {
            throw invalidInput("documentId", "학습할 과목을 지정해 주세요.");
        }

        try {
            long id = Long.parseLong(documentId);

            if (id <= 0) {
                throw invalidInput("documentId", "올바르지 않은 과목 ID입니다.");
            }

            return id;
        } catch (NumberFormatException exception) {
            throw invalidInput("documentId", "올바르지 않은 과목 ID입니다.");
        }
    }

    private SubjectProgress validateSubject(long memberId, long documentId) {
        Optional<SubjectProgress> result =
                scheduleSubjectRepository.findByDocumentIdForUpdate(documentId);

        resourceAccessService.requireUsableDocument(memberId, documentId);

        SubjectProgress subject = result.orElseThrow(() ->
                invalidInput("documentId", "과목 진도가 준비되지 않았습니다."));

        if (!scheduleSubjectRepository.hasCompletedProcessing(subject.sourceId())) {
            throw invalidInput("documentId", "자료 처리가 완료되지 않았습니다.");
        }

        if (subject.completed()) {
            throw invalidInput("documentId", "이미 학습을 완료한 과목입니다.");
        }

        return subject;
    }

    private void validateActivityCount(
            SubjectProgress subject, ActivityType activityType) {

        long subtopicId = subject.currentSubtopicId() != null
                ? subject.currentSubtopicId()
                : scheduleSubjectRepository.findFirstSubtopicId(subject.sourceId())
                .orElseThrow(() ->
                        invalidInput("documentId", "학습할 소주제가 없습니다."));

        int requiredCount = switch (activityType) {
            case FLASHCARD -> FLASHCARD_COUNT;
            case TIMED_OX, MULTIPLE_CHOICE -> OBJECTIVE_QUESTION_COUNT;
            case WRITTEN_ANSWER -> SUBJECTIVE_QUESTION_COUNT;
            case REST -> throw invalidInput("activityType",
                    "학습 활동 유형을 확인해 주세요.");
        };

        long availableCount = activityType == ActivityType.FLASHCARD
                ? scheduleSubjectRepository.countFlashcards(subtopicId)
                : scheduleSubjectRepository.countQuestions(subtopicId, activityType);

        if (availableCount < requiredCount) {
            throw invalidInput("activityType",
                    "해당 활동의 문항 또는 카드 수가 부족합니다.");
        }
    }

    private List<SlotSelection> normalizeSlots(MonthlyScheduleRequest request) {
        return validateAndSortSlots(request).stream()
                .map(slot -> {
                    ActivityType activityType = toActivityType(slot.activityType());
                    Long documentId = validateDocumentId(
                            slot.documentId(), activityType);

                    return new SlotSelection(
                            slot.position().shortValue(),
                            activityType,
                            documentId
                    );
                })
                .toList();
    }

    private record SlotSelection(
            short position,
            ActivityType activityType,
            Long documentId
    ) {
    }

    private Long resolveProgressId(long memberId, SlotSelection selection) {
        if (selection.activityType() == ActivityType.REST) {
            return null;
        }

        SubjectProgress subject = validateSubject(
                memberId, selection.documentId());

        validateActivityCount(subject, selection.activityType());

        return subject.progressId();
    }

    private MonthPlan getOrCreateMonthPlan(ScheduleGameRepository.GameState game) {
        return getOrCreateMonthPlan(game.gameId(), game.year(), game.month());
    }

    // 딸을 잠근 뒤 목적지 월만 준비한다. 이미 저장한 일정과 완료 기록은 그대로 둔다. (DBG-API-001)
    @Transactional(propagation = Propagation.MANDATORY)
    public MonthPlan getOrCreateMonthPlan(long gameId, short year, short month) {
        return monthPlanRepository.findByDaughterIdAndGameYearAndGameMonthForUpdate(gameId, year, month)
                .orElseGet(() -> monthPlanRepository.save(new MonthPlan(gameId, year, month)));
    }

    private ActionSlot createSlot(
            long memberId, MonthPlan monthPlan, SlotSelection selection) {

        Long progressId = resolveProgressId(memberId, selection);

        return actionSlotRepository.save(new ActionSlot(
                monthPlan.getMonthPlanId(),
                selection.position(),
                selection.activityType(),
                progressId
        ));
    }

    private PlannedSubject getPlannedSubject(ActionSlot slot) {
        if (slot.getProgressId() == null) {
            return null;
        }

        return scheduleSubjectRepository
                .findByProgressIdForUpdate(slot.getProgressId())
                .orElseThrow(() ->
                        new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR));
    }

    private ActionSlot replanSlot(
            long memberId, ActionSlot slot,
            SlotSelection selection, boolean planLocked) {

        PlannedSubject plannedSubject = getPlannedSubject(slot);

        Long currentDocumentId = plannedSubject == null
                ? null : plannedSubject.documentId();

        if (slot.getActivityType() == selection.activityType()
                && Objects.equals(currentDocumentId, selection.documentId())) {

            // 편성 중에는 기존과 동일한 활동이라도 현재 과목의 학습 가능 상태를 다시 확인한다.
            // 잠긴 일정의 변경 없는 행동칸은 기존 진행 기록을 보존한다. (SCH-API-001)
            if (!planLocked) {
                resolveProgressId(memberId, selection);
            }

            return slot;
        }

        boolean removedSubject = plannedSubject != null
                && plannedSubject.removed();

        if (slot.getStatus() != ActionSlotStatus.NOT_STARTED
                || (planLocked && !removedSubject)) {
            throw new BusinessException(ErrorCode.SCHEDULE_NOT_ALLOWED);
        }

        Long progressId = resolveProgressId(memberId, selection);
        slot.replan(selection.activityType(), progressId);

        return slot;
    }

    private List<ActionSlot> saveSlots(
            long memberId, MonthPlan monthPlan,
            List<SlotSelection> selections) {

        List<ActionSlot> existingSlots =
                actionSlotRepository.findByMonthPlanIdForUpdate(
                        monthPlan.getMonthPlanId());

        if (monthPlan.getPlanState() != MonthPlanState.PLANNING
                && monthPlan.getPlanState() != MonthPlanState.IN_PROGRESS) {
            throw new BusinessException(ErrorCode.SCHEDULE_NOT_ALLOWED);
        }

        boolean planLocked = monthPlan.getPlanState() != MonthPlanState.PLANNING
                || existingSlots.stream().anyMatch(
                slot -> slot.getStatus() != ActionSlotStatus.NOT_STARTED);

        List<ActionSlot> savedSlots = new ArrayList<>();

        for (SlotSelection selection : selections) {
            ActionSlot existing = existingSlots.stream()
                    .filter(slot -> slot.getSlotNo() == selection.position())
                    .findFirst()
                    .orElse(null);

            if (existing == null) {
                if (planLocked) {
                    throw new BusinessException(ErrorCode.SCHEDULE_NOT_ALLOWED);
                }

                savedSlots.add(createSlot(memberId, monthPlan, selection));
            } else {
                savedSlots.add(replanSlot(
                        memberId, existing, selection, planLocked));
            }
        }

        return savedSlots;
    }

    private String toApiActivityType(ActivityType activityType) {
        return switch (activityType) {
            case TIMED_OX -> "TRUE_FALSE";
            case WRITTEN_ANSWER -> "SUBJECTIVE";
            default -> activityType.name();
        };
    }

    private MonthlyScheduleResponse toResponse(
            MonthPlan monthPlan, List<ActionSlot> savedSlots) {

        List<SlotResponse> slots = savedSlots.stream()
                .map(slot -> {
                    PlannedSubject subject = getPlannedSubject(slot);

                    return new SlotResponse(
                            slot.getSlotId().toString(),
                            slot.getSlotNo(),
                            toApiActivityType(slot.getActivityType()),
                            subject == null ? null
                                    : Long.toString(subject.documentId())
                    );
                })
                .toList();

        return new MonthlyScheduleResponse(
                monthPlan.getGameYear(),
                monthPlan.getGameMonth(),
                slots
        );
    }

    @Transactional
    public IdempotencyResult<JsonNode> saveSchedule(
            long memberId, long gameId, int year, int month,
            String key, MonthlyScheduleRequest request) {

        List<SlotSelection> selections = normalizeSlots(request);

        String operation = "PUT /v1/games/%d/years/%d/months/%d/schedule"
                .formatted(gameId, year, month);

        return idempotencyService.execute(
                memberId,
                key,
                false,
                operation,
                gameId,
                selections,
                () -> resourceAccessService.requireGame(memberId, gameId),
                () -> new IdempotencyResult<>(
                        HttpStatus.OK.value(),
                        applySchedule(memberId, gameId, year, month, selections))
        );
    }

    private MonthlyScheduleResponse applySchedule(
            long memberId, long gameId, int year, int month,
            List<SlotSelection> selections) {

        ScheduleGameRepository.GameState game =
                validateGame(memberId, gameId, year, month);

        MonthPlan monthPlan = getOrCreateMonthPlan(game);

        List<ActionSlot> savedSlots =
                saveSlots(memberId, monthPlan, selections);

        return toResponse(monthPlan, savedSlots);
    }
}
