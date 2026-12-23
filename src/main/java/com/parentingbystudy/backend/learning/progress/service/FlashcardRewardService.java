package com.parentingbystudy.backend.learning.progress.service;

import com.parentingbystudy.backend.learning.progress.repository.FlashcardRewardRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class FlashcardRewardService {

    private final FlashcardRewardRepository repository;

    /**
     * 소주제의 첫 완료 보상을 지급한 것으로 기록하고, 이번이 첫 지급이면 true를 반환한다.
     * 딸이 바뀌어도 회원의 과목 진도에 남은 기록으로 판단한다. (ACT-001)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean claimFirstReward(long progressId, long subtopicId) {
        return repository.markGranted(progressId, subtopicId) == 1;
    }
}
