package com.parentingbystudy.backend.learning.content.service;

import com.parentingbystudy.backend.learning.content.dto.response.FlashcardBoxResponse;
import com.parentingbystudy.backend.learning.content.dto.response.FlashcardBoxResponse.Card;
import com.parentingbystudy.backend.learning.content.dto.response.FlashcardBoxResponse.Source;
import com.parentingbystudy.backend.learning.content.repository.FlashcardBoxRepository;
import com.parentingbystudy.backend.learning.content.repository.FlashcardBoxRepository.SavedCardRow;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class FlashcardBoxService {

    // 보관함은 과목과 별도로 회원당 하나이며 최대 50장이다. (DOC-012)
    public static final int MAX_CARDS = 50;

    private final FlashcardBoxRepository repository;

    // 행동칸 시작 전 비표시는 화면에서 제어하므로 조회 시점을 제한하지 않는다. (DOC-API-005)
    @Transactional(readOnly = true)
    public FlashcardBoxResponse getSavedCards(long memberId) {
        // DB에서 읽은 줄을 응답용 카드로 하나씩 바꾼다.
        List<Card> cards = repository.findSavedCards(memberId).stream().map(this::toCard).toList();
        return new FlashcardBoxResponse(cards, cards.size(), MAX_CARDS);
    }

    // DB 조회 결과 한 줄을 응답 카드 한 장으로 바꾼다. ID는 명세에 맞춰 문자열로 보낸다.
    private Card toCard(SavedCardRow row) {
        String documentId = row.documentId() == null ? null : row.documentId().toString();
        String locator = SourceLocationFormatter.format(row.locatorId(), row.page(), row.startLine(), row.endLine(),
                row.heading(), row.paragraph());
        return new Card(row.savedCardId().toString(), row.subject(), row.term(), row.meaning(),
                new Source(documentId, locator));
    }
}
