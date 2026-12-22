package com.parentingbystudy.backend.festival.result.service;

import com.parentingbystudy.backend.festival.core.dto.response.FestivalResultResponse;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.entity.FestivalState;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.festival.core.service.FestivalConstants;
import com.parentingbystudy.backend.festival.core.service.FestivalMonthTransitionStarter;
import com.parentingbystudy.backend.festival.result.entity.FestivalGrade;
import com.parentingbystudy.backend.festival.result.entity.FestivalPlace;
import com.parentingbystudy.backend.festival.result.entity.FestivalRankRule;
import com.parentingbystudy.backend.festival.result.entity.FestivalResult;
import com.parentingbystudy.backend.festival.result.repository.FestivalRankRuleRepository;
import com.parentingbystudy.backend.festival.result.repository.FestivalResultRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FestivalResultService implements FestivalResultFinalizer {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Seoul");

    private final FestivalRepository festivalRepository;
    private final FestivalRankRuleRepository rankRuleRepository;
    private final FestivalResultRepository festivalResultRepository;
    private final FestivalRewardGranter rewardGranter;
    private final FestivalMonthTransitionStarter monthTransitionStarter;
    private final Clock clock;

    @Autowired
    public FestivalResultService(
            FestivalRepository festivalRepository,
            FestivalRankRuleRepository rankRuleRepository,
            FestivalResultRepository festivalResultRepository,
            FestivalRewardGranter rewardGranter,
            FestivalMonthTransitionStarter monthTransitionStarter
    ) {
        this(
                festivalRepository,
                rankRuleRepository,
                festivalResultRepository,
                rewardGranter,
                monthTransitionStarter,
                Clock.system(BUSINESS_ZONE)
        );
    }

    FestivalResultService(
            FestivalRepository festivalRepository,
            FestivalRankRuleRepository rankRuleRepository,
            FestivalResultRepository festivalResultRepository,
            FestivalRewardGranter rewardGranter,
            FestivalMonthTransitionStarter monthTransitionStarter,
            Clock clock
    ) {
        this.festivalRepository = festivalRepository;
        this.rankRuleRepository = rankRuleRepository;
        this.festivalResultRepository = festivalResultRepository;
        this.rewardGranter = rewardGranter;
        this.monthTransitionStarter = monthTransitionStarter;
        this.clock = clock;
    }

    /**
     * 토너먼트 최종 순위로 등급과 보상을 판정해 스탯·금화·확정 결과를 한 트랜잭션으로 반영하고 11월 전환을 호출한다 (FES-API-006).
     * 이미 보상이 지급된 수확제는 중복 지급 없이 기존 확정 결과를 반환하며, 건너뜀·가출 불참 상태는 보상을 지급하지 않는다.
     */
    @Override
    @Transactional
    public FestivalResultResponse finalizeFestivalResult(
            Long festivalId,
            Long daughterId,
            int year,
            FestivalEventKind eventKind,
            FestivalPlace finalPlace
    ) {
        validateInputs(festivalId, daughterId, year, eventKind, finalPlace);

        Festival festival = festivalRepository.findByFestivalIdForUpdate(festivalId)
                .orElseThrow(() -> new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR));

        if (!Objects.equals(festival.getDaughterId(), daughterId) || festival.getGameYear() != year) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }

        // 건너뛰기·가출 불참 수확제는 등급과 보상을 지급하지 않는다. (FES-006)
        if (festival.getFestivalState() == FestivalState.SKIPPED
                || festival.getFestivalState() == FestivalState.RUNAWAY_ABSENT) {
            throw new BusinessException(ErrorCode.FESTIVAL_ALREADY_FINISHED);
        }

        if (festival.getEventKind() == null || festival.getEventKind() != eventKind) {
            throw new BusinessException(ErrorCode.FESTIVAL_EVENT_NOT_SELECTED);
        }

        FestivalResult existingResult = festivalResultRepository.findByFestivalId(festivalId)
                .orElse(null);

        // 동일 수확제 보상은 중복 지급하지 않고 기존 확정 결과를 반환한다. (FES-006)
        if (existingResult != null && existingResult.isRewarded()) {
            if (festival.getFestivalState() != FestivalState.COMPLETED) {
                festivalRepository.save(festival.complete());
            }
            return toResponse(eventKind, existingResult, FestivalConstants.NEXT_MONTH_AFTER_FESTIVAL);
        }

        OffsetDateTime now = OffsetDateTime.now(clock);
        FestivalRankRule rankRule = existingResult != null
                ? existingResult.getRankRule()
                : resolveRankRule(finalPlace);

        int actualStatDelta = rewardGranter.grantReward(
                daughterId,
                eventKind.getStatType(),
                rankRule.getStatBonus(),
                rankRule.getGoldBonus()
        );
        int actualGold = rankRule.getGoldBonus();

        FestivalResult toSave = existingResult != null
                ? existingResult.markRewarded(actualStatDelta, actualGold, now)
                : FestivalResult.createRewarded(festivalId, rankRule, now, actualStatDelta, actualGold, now);

        FestivalResult savedResult = festivalResultRepository.save(toSave);
        if (festival.getFestivalState() != FestivalState.COMPLETED) {
            festivalRepository.save(festival.complete());
        }

        int nextMonth = monthTransitionStarter.transitionAfterFestivalComplete(daughterId, year);
        return toResponse(eventKind, savedResult, nextMonth);
    }

    private void validateInputs(
            Long festivalId,
            Long daughterId,
            int year,
            FestivalEventKind eventKind,
            FestivalPlace finalPlace
    ) {
        if (festivalId == null || festivalId < 1
                || daughterId == null || daughterId < 1
                || year < FestivalConstants.MIN_GAME_YEAR || year > FestivalConstants.MAX_GAME_YEAR
                || eventKind == null
                || finalPlace == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }
    }

    // DB 기준표가 비어 있을 때 명세 기준안(S +3·600G, A +2·450G, B +1·300G, C +0·150G)을 안전하게 보충한다. (FES-API-006)
    private FestivalRankRule resolveRankRule(FestivalPlace finalPlace) {
        return rankRuleRepository.findByPlaceCode(finalPlace)
                .orElseGet(() -> {
                    for (BaselineRule rule : BASELINE_RULES) {
                        rankRuleRepository.insertIfAbsent(
                                rule.place().name(),
                                rule.grade().name(),
                                rule.statBonus(),
                                rule.goldBonus()
                        );
                    }
                    return rankRuleRepository.findByPlaceCode(finalPlace)
                            .orElseThrow(() -> new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR));
                });
    }

    private FestivalResultResponse toResponse(
            FestivalEventKind eventKind,
            FestivalResult result,
            int nextMonth
    ) {
        return new FestivalResultResponse(
                result.getRankRule().getPlaceCode().toApiCode(),
                result.getRankRule().getGradeCode().name(),
                eventKind.getStatType().name(),
                result.resolveStatBonus(),
                result.resolveGold(),
                nextMonth
        );
    }

    private static final BaselineRule[] BASELINE_RULES = {
            new BaselineRule(FestivalPlace.WINNER, FestivalGrade.S, 3, 600),
            new BaselineRule(FestivalPlace.RUNNER_UP, FestivalGrade.A, 2, 450),
            new BaselineRule(FestivalPlace.SEMIFINALIST, FestivalGrade.B, 1, 300),
            new BaselineRule(FestivalPlace.QUARTERFINALIST, FestivalGrade.C, 0, 150)
    };

    private record BaselineRule(FestivalPlace place, FestivalGrade grade, int statBonus, int goldBonus) {
    }
}
