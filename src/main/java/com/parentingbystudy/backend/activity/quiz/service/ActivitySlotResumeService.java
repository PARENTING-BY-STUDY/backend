package com.parentingbystudy.backend.activity.quiz.service;

import com.parentingbystudy.backend.activity.quiz.dto.response.ActivitySlotDetailResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;

@Service
@RequiredArgsConstructor
public class ActivitySlotResumeService {

    private final ActivitySlotDetailService activitySlotDetailService;
    private final TimedOxAnswerService timedOxAnswerService;
    private final Clock clock;

    // 만료를 확정한 뒤 새 조회에서 커밋된 다음 문항을 읽는다. (ACT-API-011)
    public ActivitySlotDetailResponse getDetail(long memberId, long gameId, long slotId) {
        Instant checkedAt = clock.instant();
        ActivitySlotDetailResponse detail =
                activitySlotDetailService.findStoredDetail(memberId, gameId, slotId);

        if (detail.question() == null
                || !"TRUE_FALSE".equals(detail.question().type())
                || !Integer.valueOf(0).equals(detail.remainingTimeSec())) {
            return detail;
        }

        timedOxAnswerService.expireCurrentQuestion(
                memberId, gameId, slotId,
                Long.parseLong(detail.question().questionId()), checkedAt);

        return activitySlotDetailService.findStoredDetail(memberId, gameId, slotId);
    }
}
