package com.parentingbystudy.backend.daughter.core.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.parentingbystudy.backend.activity.core.entity.ActionSlotStatus;
import com.parentingbystudy.backend.activity.core.entity.ActivityType;
import com.parentingbystudy.backend.document.dto.response.DocumentProcessingStatusResponse.Status;
import com.parentingbystudy.backend.relationship.entity.EmotionCode;

import java.util.List;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record DaughterMainResponse(
        String gameId,
        int year,
        int month,
        DaughterInfo daughter,
        Stats stats,
        int gold,
        EmotionCode emotion,
        String subtopicAdvanceMode,
        Schedule schedule,
        boolean waitingForSubtopic,
        List<ResumeCandidate> resumeCandidates,
        List<Subject> subjects,
        boolean runaway,
        Ending ending
) {
    public record DaughterInfo(String name, int age, int appearanceStage) {
    }

    public record Stats(int affection, int knowledge, int logic, int agility,
                        int sensitivity, int stress) {
    }

    public record Schedule(List<Slot> slots) {
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Slot(String slotId, int position, ActivityType activityType,
                       String documentId, ActionSlotStatus status) {
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record ResumeCandidate(String documentId, String documentName, Status status,
                                  String subtopicId, String subtopicTitle) {
    }

    public record Subject(String documentId, Status status, Progress progress) {
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Progress(String currentSubtopicId, int completed, int total,
                           boolean advanceEligible, boolean nextSubtopicAvailable) {
    }

    public record Ending(String endingId, String job, String grade) {
    }
}
