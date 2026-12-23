package com.parentingbystudy.backend.learning.content.service;

import com.parentingbystudy.backend.learning.content.repository.FlashcardBoxSaveRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
@RequiredArgsConstructor
public class FlashcardBoxSaveService {

    private final FlashcardBoxSaveRepository repository;

    /**
     * 카드를 전달한 순서대로 보관하고 50장을 넘으면 가장 먼저 보관한 카드부터 제거한다.
     * 행동칸 완료와 함께 저장되거나 취소되어야 하므로 호출자의 트랜잭션 안에서 사용한다. (DOC-012, ACT-API-001)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void saveCards(long memberId, String subjectLabel, List<Long> cardIds, Instant savedAt) {
        // 세 장 모두 통과(PASS)를 골랐으면 보관할 카드가 없다.
        if (cardIds.isEmpty()) {
            return;
        }
        // 보관함 잠금 → 새 카드 저장 → 50장을 넘은 만큼 오래된 카드 제거 순서로 처리한다.
        repository.lockBox(memberId);
        cardIds.forEach(cardId -> repository.saveIfAbsent(memberId, cardId, subjectLabel, savedAt));
        repository.deleteOldestOver(memberId, FlashcardBoxService.MAX_CARDS);
    }
}
