package com.parentingbystudy.backend.festival.core.service;

import com.parentingbystudy.backend.festival.bracket.service.FestivalBracketService;
import com.parentingbystudy.backend.festival.content.service.FestivalContentGenerationStarter;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 일반 종목 선택과 디버그 실행이 같은 절차로 수확제를 시작하도록 한다. (FES-API-001, DBG-API-004)
@Service
@RequiredArgsConstructor
public class FestivalStartService {

    private final FestivalRepository festivalRepository;
    private final FestivalBracketService festivalBracketService;
    private final FestivalContentGenerationStarter contentGenerationStarter;

    /**
     * 종목을 저장한 수확제의 대진(FES-API-009)을 만들고 선택 종목 문제 생성(AI-API-004)을 시작한다.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Festival start(Festival festival) {
        if (festival.getFestivalId() == null) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }
        festivalBracketService.generateBracket(festival.getFestivalId());

        FestivalContentState startedState = contentGenerationStarter.startGeneration(
                festival.getFestivalId(),
                festival.getDaughterId(),
                festival.getGameYear(),
                festival.getEventKind()
        );
        if (startedState == null || startedState == festival.getContentState()) {
            return festival;
        }
        return festivalRepository.save(festival.selectEvent(festival.getEventKind(), startedState));
    }
}
