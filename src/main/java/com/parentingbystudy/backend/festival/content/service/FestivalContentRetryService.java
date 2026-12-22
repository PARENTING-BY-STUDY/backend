package com.parentingbystudy.backend.festival.content.service;

import com.parentingbystudy.backend.festival.content.dto.response.FestivalContentRetryResponse;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.entity.FestivalFailureStep;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.festival.core.service.FestivalConstants;
import com.parentingbystudy.backend.festival.core.service.FestivalDaughterReader;
import com.parentingbystudy.backend.festival.core.service.FestivalDaughterSnapshot;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.ErrorResponse;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class FestivalContentRetryService {

    private final FestivalDaughterReader daughterReader;
    private final FestivalRepository festivalRepository;
    private final FestivalContentGenerationStarter contentGenerationStarter;

    /**
     * AI 생성 오류로 최종 실패(FAILED)한 수확제 선택 종목의 문제 생성을 수동 재시도한다 (FES-API-010, D-수확제-02).
     * 재시도 접수 시 contentState를 PROCESSING으로 전환하고 실패 사유·실패 단계·재시도 횟수를 초기화한다.
     */
    @Transactional
    public FestivalContentRetryResponse retryContent(Long memberId, Long gameId, int year) {
        validatePathParameters(gameId, year);

        FestivalDaughterSnapshot daughter = daughterReader.findById(gameId)
                .orElseThrow(() -> new BusinessException(ErrorCode.GAME_NOT_FOUND));

        if (!Objects.equals(daughter.memberId(), memberId)) {
            throw new BusinessException(ErrorCode.GAME_ACCESS_DENIED);
        }

        // 같은 연차 수확제에 대한 동시 재시도 요청이 중복 접수되지 않도록 행 잠금으로 조회한다 (FES-API-010)
        Festival festival = festivalRepository.findByDaughterIdAndGameYearForUpdate(gameId, year)
                .orElseThrow(() -> new BusinessException(ErrorCode.FESTIVAL_CONTENT_NOT_FAILED));

        if (!festival.canRetryContent()) {
            throw new BusinessException(ErrorCode.FESTIVAL_CONTENT_NOT_FAILED);
        }

        FestivalFailureStep previousFailureStep = festival.getContentFailureStep();
        FestivalContentState startedState = contentGenerationStarter.retryGeneration(
                festival.getFestivalId(),
                gameId,
                year,
                festival.getEventKind(),
                previousFailureStep
        );
        FestivalContentState nextContentState = startedState != null
                ? startedState
                : FestivalContentState.PROCESSING;

        Festival retried = festivalRepository.save(festival.retryContent(nextContentState));
        return new FestivalContentRetryResponse(year, retried.getContentState().toApiCode());
    }

    private void validatePathParameters(Long gameId, int year) {
        if (gameId == null || gameId < 1) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError("gameId", "1 이상의 정수여야 합니다."))
            );
        }
        if (year < FestivalConstants.MIN_GAME_YEAR || year > FestivalConstants.MAX_GAME_YEAR) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError(
                            "year",
                            FestivalConstants.MIN_GAME_YEAR + "~" + FestivalConstants.MAX_GAME_YEAR + " 범위여야 합니다."
                    ))
            );
        }
    }
}
