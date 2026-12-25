package com.parentingbystudy.backend.ending.service;

import com.parentingbystudy.backend.ending.dto.response.EndingResultResponse;
import com.parentingbystudy.backend.ending.dto.response.EndingResultResponse.Ending;
import com.parentingbystudy.backend.ending.dto.response.EndingResultResponse.LockedEnding;
import com.parentingbystudy.backend.ending.repository.EndingJudgmentRepository;
import com.parentingbystudy.backend.ending.repository.EndingJudgmentRepository.EndingCatalogEntry;
import com.parentingbystudy.backend.ending.repository.EndingJudgmentRepository.EndingResult;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class EndingQueryService {

    private final ResourceAccessService resourceAccessService;
    private final EndingJudgmentRepository endingJudgmentRepository;

    // 판정 후 구독 시작·만료 시에도 최초 판정 결과를 그대로 반환한다. (END-API-002)
    @Transactional(readOnly = true)
    public EndingResultResponse getEnding(long memberId, long gameId) {
        resourceAccessService.requireGame(memberId, gameId);

        EndingResult result = endingJudgmentRepository.findByDaughterId(gameId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ENDING_NOT_DECIDED));
        return toResponse(result);
    }

    // 가출 중 엔딩 확정 시에도 동일한 응답 형식을 사용한다. (REL-API-006)
    @Transactional(readOnly = true)
    public EndingResultResponse toResponse(EndingResult result) {
        List<EndingCatalogEntry> catalog = endingJudgmentRepository.findCatalog();

        EndingCatalogEntry granted = findEntry(catalog, result.grantedEndingId());
        Ending ending = new Ending(
                Integer.toString(granted.endingId()),
                granted.endingName(),
                granted.gradeCode()
        );
        // 잠금 엔딩이 없을 시 빈 배열을 반환한다. (END-API-002)
        if (result.lockedEndingId() == null) {
            return new EndingResultResponse(ending, List.of());
        }

        EndingCatalogEntry locked = findEntry(catalog, result.lockedEndingId());
        LockedEnding lockedEnding = new LockedEnding(
                Integer.toString(locked.endingId()),
                locked.endingName(),
                locked.gradeCode(),
                true
        );
        return new EndingResultResponse(ending, List.of(lockedEnding));
    }

    // 저장된 엔딩 번호가 목록에 없을 시 서버 오류로 처리한다.
    private static EndingCatalogEntry findEntry(List<EndingCatalogEntry> catalog, int endingId) {
        return catalog.stream()
                .filter(entry -> entry.endingId() == endingId)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "tbl_ending_catalog에 없는 엔딩 번호: endingId=" + endingId));
    }
}
