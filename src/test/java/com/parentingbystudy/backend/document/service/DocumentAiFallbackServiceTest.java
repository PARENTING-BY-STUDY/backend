package com.parentingbystudy.backend.document.service;

import com.parentingbystudy.backend.document.repository.DocumentAiFallbackRepository;
import com.parentingbystudy.backend.document.repository.SourceProcessingAttemptRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.learning.content.service.FlashcardCreationService;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Clock;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class DocumentAiFallbackServiceTest {

    @ParameterizedTest
    @CsvSource({"0,1", "1,2", "3,4", "9,4"})
    void limitsRetriesAndHidesInternalMessage(int configured, int expectedCalls) {
        var calls = new AtomicInteger();
        var service = service(configured);
        var error = assertThrows(BusinessException.class, () -> service.executeWithRetry(() -> {
            calls.incrementAndGet();
            throw new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE, "내부 오류 정보", null);
        }));
        assertEquals(expectedCalls, calls.get());
        assertEquals(ErrorCode.AI_SERVICE_UNAVAILABLE, error.getErrorCode());
        assertEquals(ErrorCode.AI_SERVICE_UNAVAILABLE.getMessage(), error.getMessage());
    }

    @Test
    void returnsNoEvidenceAnswerWithoutFurtherRetries() {
        var calls = new AtomicInteger();
        String answer = service(3).executeWithRetry(() -> {
            if (calls.incrementAndGet() == 1) {
                throw new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE);
            }
            return "자료에서 근거를 찾지 못해 모르겠습니다.";
        });
        assertEquals(2, calls.get());
        assertEquals("자료에서 근거를 찾지 못해 모르겠습니다.", answer);
    }

    @Test
    void propagatesOtherErrorsImmediately() {
        var calls = new AtomicInteger();
        var invalid = new BusinessException(ErrorCode.INVALID_INPUT);
        assertSame(invalid, assertThrows(BusinessException.class, () -> service(3).executeWithRetry(() -> {
            calls.incrementAndGet();
            throw invalid;
        })));
        assertEquals(1, calls.get());
    }

    private DocumentAiFallbackService service(int retries) {
        return new DocumentAiFallbackService(mock(SourceProcessingAttemptRepository.class),
                mock(DocumentAiFallbackRepository.class), Clock.systemUTC(), retries,
                mock(ApplicationEventPublisher.class), mock(FlashcardCreationService.class));
    }
}
