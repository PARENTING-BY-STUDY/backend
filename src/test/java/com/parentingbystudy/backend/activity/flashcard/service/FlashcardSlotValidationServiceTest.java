package com.parentingbystudy.backend.activity.flashcard.service;

import com.parentingbystudy.backend.activity.core.entity.ActionSlot;
import com.parentingbystudy.backend.activity.core.repository.ActionSlotRepository;
import com.parentingbystudy.backend.activity.flashcard.repository.FlashcardSlotRepository;
import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.document.service.DocumentProcessingStatusService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import com.parentingbystudy.backend.schedule.repository.MonthPlanRepository;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 플래시카드 행동칸 검사 단위 테스트
// DB 제약 때문에 실제 DB로는 만들 수 없는 상황을 가짜 객체(mock)로 확인한다.
class FlashcardSlotValidationServiceTest {

    @Test
    void rejectsSlotWithoutProgress() {
        FlashcardSlotRepository repository = mock(FlashcardSlotRepository.class);
        FlashcardSlotValidationService service = new FlashcardSlotValidationService(
                mock(DaughterService.class), mock(MonthPlanRepository.class), mock(ActionSlotRepository.class),
                repository, mock(ResourceAccessService.class), mock(DocumentProcessingStatusService.class));
        // 진도 ID가 비어 있는 행동칸을 만든다.
        ActionSlot slot = mock(ActionSlot.class);
        when(slot.getProgressId()).thenReturn(null);

        // 서버 오류(500)가 아니라 자료 없음(404)으로 처리하고 과목은 조회하지 않는다.
        assertThatThrownBy(() -> service.requireUsableSubject(1L, slot))
                .isInstanceOfSatisfying(BusinessException.class, exception ->
                        assertThat(exception.getErrorCode())
                                .isEqualTo(ErrorCode.DOCUMENT_NOT_FOUND));
        verifyNoInteractions(repository);
    }
}
