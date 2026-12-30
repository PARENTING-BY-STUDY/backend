package com.parentingbystudy.backend.document.service;

import com.parentingbystudy.backend.document.repository.MemberMaterialRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.security.ResourceAccessRepository;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// 자료 보관 한도 검사 단위 테스트 (DOC-API-003, DOC-API-012)
class DocumentLimitServiceTest {

    private static final long MEMBER = 1L;
    private static final Instant NOW = Instant.parse("2026-12-29T00:00:00Z");

    private final MemberMaterialRepository materials = mock(MemberMaterialRepository.class);
    private final ResourceAccessRepository access = mock(ResourceAccessRepository.class);
    private final DocumentLimitService service =
            new DocumentLimitService(materials, access, Clock.fixed(NOW, ZoneOffset.UTC));

    // 1. 한도보다 적게 보유 시 통과 (무료 1개, 유료 10개)
    @ParameterizedTest
    @CsvSource({"false, 0", "true, 9"})
    void allowsBelowLimit(boolean paid, long count) {
        givenMember(paid, count);

        assertThatCode(() -> service.requireAvailable(MEMBER)).doesNotThrowAnyException();
    }

    // 2. 한도만큼 보유하거나 이미 넘은 경우 거절
    @ParameterizedTest
    @CsvSource({"false, 1", "false, 2", "true, 10", "true, 11"})
    void rejectsAtLimit(boolean paid, long count) {
        givenMember(paid, count);

        assertThatThrownBy(() -> service.requireAvailable(MEMBER))
                .isInstanceOfSatisfying(BusinessException.class, exception ->
                        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.DOCUMENT_LIMIT_EXCEEDED));
    }

    // 구독 여부와 한도에 포함되는 과목 수 준비
    private void givenMember(boolean paid, long count) {
        when(access.subscriptionActive(MEMBER, NOW)).thenReturn(paid);
        when(materials.countForLimit(MEMBER)).thenReturn(count);
    }
}
