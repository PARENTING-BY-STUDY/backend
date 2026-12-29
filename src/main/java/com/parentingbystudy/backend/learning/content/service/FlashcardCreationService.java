package com.parentingbystudy.backend.learning.content.service;

import com.parentingbystudy.backend.learning.content.repository.FlashcardCreationRepository;
import com.parentingbystudy.backend.learning.content.repository.FlashcardCreationRepository.CardKey;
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
     * 이미 있는 카드는 그대로 두고 빠진 카드만 추가하므로, 재시도로 다시 불려도 안전하다.
     * 카드와 처리 결과 반영이 함께 저장되거나 함께 취소되어야 하므로 호출자의 트랜잭션 안에서만 사용한다.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void createFromNotes(long sourceId) {
        List<QaBlock> blocks = repository.findQaBlocks(sourceId);
        // 이미 저장된 카드를 먼저 넣어 두면, 앞선 시도에서 만든 카드와 같은 질문은 아래에서 건너뛴다.
        // 소주제에 카드가 있는지가 아니라 카드 한 장씩 비교하므로, 지난번에 빠진 카드는 추가된다.
        Set<CardKey> used = new HashSet<>(repository.findCardKeys(sourceId));
        int created = 0;
        for (QaBlock block : blocks) {
            Optional<FlashcardText> text = FlashcardText.parse(block.content());
            // 나눌 수 없는 칸 하나 때문에 자료 전체가 실패하지 않도록 그 칸만 건너뛴다.
            // 같은 소주제에 같은 질문이 두 번 있으면 먼저 나온 것만 카드로 만든다.
            if (text.isEmpty() || !used.add(new CardKey(block.subtopicId(), text.get().term()))) {
                continue;
            }
            repository.save(block.subtopicId(), text.get().term(), text.get().meaning(), block.locatorId());
            created++;
        }
        // 자료 내용은 로그에 남기지 않고 개수만 남긴다. skipped에는 이미 카드가 있던 칸도 들어간다.
        log.info("플래시카드 생성. sourceId={}, created={}, skipped={}", sourceId, created, blocks.size() - created);
    }
}
