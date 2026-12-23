package com.parentingbystudy.backend.learning.content.service;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import com.parentingbystudy.backend.learning.content.repository.FlashcardBoxDeletionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class FlashcardBoxDeletionService {

    private final FlashcardBoxDeletionRepository repository;
    private final ResourceAccessService resourceAccessService;
    private final IdempotencyService idempotencyService;

    // 요청 키는 선택 사항이다. 키를 보낸 재시도는 이미 지운 카드여도 처음 성공 결과를 반환한다. (DOC-API-006)
    @Transactional
    public void deleteSavedCard(long memberId, long savedCardId, String key) {
        // execute는 같은 키의 요청이 이미 성공했는지 먼저 확인하고, 처음일 때만 아래 두 단계를 실행한다.
        // 1단계: 본인의 보관 카드인지 확인 (없으면 404, 다른 회원 것이면 403)
        // 2단계: 실제 삭제 (성공하면 본문 없이 204)
        idempotencyService.execute(memberId, key, false,
                "DELETE /v1/flashcard-box/cards/%d".formatted(savedCardId), savedCardId, null,
                () -> resourceAccessService.requireSavedCard(memberId, savedCardId),
                () -> {
                    // 소유권 확인 직후 다른 요청이 먼저 지웠다면 없는 카드로 처리한다.
                    if (!repository.delete(memberId, savedCardId)) {
                        throw new BusinessException(ErrorCode.FLASHCARD_NOT_FOUND);
                    }
                    return new IdempotencyResult<>(HttpStatus.NO_CONTENT.value(), null);
                });
    }
}
