package com.parentingbystudy.backend.festival.content.service;

import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatchState;
import com.parentingbystudy.backend.festival.bracket.repository.FestivalMatchRepository;
import com.parentingbystudy.backend.festival.content.repository.FestivalQuestionRepository;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.entity.FestivalFailureStep;
import com.parentingbystudy.backend.festival.core.entity.FestivalState;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.integration.ai.dto.FestivalContentResponse.Content;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 문제 저장과 생성 상태 변경 (AI-API-004, FES-007)
@Service
public class FestivalContentStateService {

    private final FestivalRepository festivalRepository;
    private final FestivalMatchRepository matchRepository;
    private final FestivalQuestionRepository questionRepository;
    private final FestivalContentSaveService saveService;
    private final int maxRetries;

    public FestivalContentStateService(
            FestivalRepository festivalRepository,
            FestivalMatchRepository matchRepository,
            FestivalQuestionRepository questionRepository,
            FestivalContentSaveService saveService,
            @Value("${app.ai.max-retries}") int maxRetries
    ) {
        this.festivalRepository = festivalRepository;
        this.matchRepository = matchRepository;
        this.questionRepository = questionRepository;
        this.saveService = saveService;
        this.maxRetries = maxRetries;
    }

    // 문제 저장과 완료 처리를 한 번에 반영한다.
    @Transactional
    public void complete(FestivalContentTarget target, Content content, List<Long> subtopicIds) {
        findGenerating(target).ifPresent(festival -> {
            if (questionRepository.findByMatchIdOrderByQuestionNoAsc(target.matchId()).isEmpty()) {
                saveService.saveContent(target, content, subtopicIds);
            }
            festivalRepository.save(festival.completeContent());
        });
    }

    /**
     * 실패를 기록하고 재시도할 수 없거나 자동 재시도 횟수를 모두 쓰면 최종 실패로 바꾼다.
     *
     * @return 자동 재시도가 남아 있으면 이번이 몇 번째 재시도인지, 더 처리할 필요가 없으면 0
     */
    @Transactional
    public int recordFailure(
            FestivalContentTarget target,
            FestivalFailureStep step,
            String reason,
            boolean retryable
    ) {
        Festival festival = findGenerating(target).orElse(null);
        if (festival == null) {
            return 0;
        }
        if (!retryable || festival.getContentRetryCount() >= maxRetries) {
            festivalRepository.save(festival.failContent(step, reason));
            return 0;
        }
        return festivalRepository.save(festival.scheduleContentRetry()).getContentRetryCount();
    }

    // 응답을 기다리는 동안 디버그 재실행 등으로 교체·종료된 수확제에는 결과를 반영하지 않는다. (DBG-API-004)
    private Optional<Festival> findGenerating(FestivalContentTarget target) {
        return festivalRepository.findByFestivalIdForUpdate(target.festivalId())
                .filter(festival -> festival.getFestivalState() == FestivalState.IN_PROGRESS)
                .filter(festival -> festival.getContentState() == FestivalContentState.PENDING
                        || festival.getContentState() == FestivalContentState.PROCESSING)
                .filter(festival -> matchRepository.findById(target.matchId())
                        .filter(match -> match.getMatchState() == FestivalMatchState.IN_PROGRESS)
                        .isPresent());
    }
}
