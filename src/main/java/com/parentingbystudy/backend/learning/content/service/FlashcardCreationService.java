package com.parentingbystudy.backend.learning.content.service;

import com.parentingbystudy.backend.learning.content.repository.FlashcardCreationRepository;
import com.parentingbystudy.backend.learning.content.repository.FlashcardCreationRepository.QaBlock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

// 플래시카드는 AI가 따로 만들지 않고, 게임이 정리 노트의 문답으로 구성한다. (AI-API-003, 기획서 6-1)
@Slf4j
@Service
@RequiredArgsConstructor
public class FlashcardCreationService {

    private final FlashcardCreationRepository repository;

    /**
     * 자료의 모든 소주제에서 문답 칸 하나를 카드 한 장으로 저장한다.
     * 카드와 처리 결과 반영이 함께 저장되거나 함께 취소되어야 하므로 호출자의 트랜잭션 안에서만 사용한다.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void createFromNotes(long sourceId) {
        List<QaBlock> blocks = repository.findQaBlocksWithoutCards(sourceId);
        // 같은 소주제에 같은 질문이 두 번 있으면 먼저 나온 것만 카드로 만든다.
        Set<Card> used = new HashSet<>();
        int created = 0;
        for (QaBlock block : blocks) {
            Optional<FlashcardText> text = FlashcardText.parse(block.content());
            // 나눌 수 없는 칸 하나 때문에 자료 전체가 실패하지 않도록 그 칸만 건너뛴다.
            if (text.isEmpty() || !used.add(new Card(block.subtopicId(), text.get().term()))) {
                continue;
            }
            repository.save(block.subtopicId(), text.get().term(), text.get().meaning(), block.locatorId());
            created++;
        }
        // 자료 내용은 로그에 남기지 않고 개수만 남긴다.
        log.info("플래시카드 생성. sourceId={}, created={}, skipped={}", sourceId, created, blocks.size() - created);
    }

    // 중복 확인용 묶음 (소주제 + 앞면)
    private record Card(long subtopicId, String term) {
    }
}
