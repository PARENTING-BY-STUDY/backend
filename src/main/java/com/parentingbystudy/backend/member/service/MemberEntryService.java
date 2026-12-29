package com.parentingbystudy.backend.member.service;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.member.dto.response.MemberEntryResponse;
import com.parentingbystudy.backend.member.dto.response.MemberEntryResponse.NextScreen;
import com.parentingbystudy.backend.member.repository.MemberEntryRepository;
import com.parentingbystudy.backend.member.repository.MemberEntryRepository.EntryState;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

@Service
@RequiredArgsConstructor
public class MemberEntryService {

    private final MemberEntryRepository repository;
    private final Clock clock;

    @Transactional(readOnly = true)
    public MemberEntryResponse getEntry(long memberId) {
        EntryState state = repository.findByMemberId(memberId, clock.instant())
                .orElseThrow(() -> new BusinessException(ErrorCode.AUTH_TOKEN_INVALID));

        // 탈퇴 유예 안내는 활성 육성 상태보다 우선하며 gameId는 공개하지 않는다. (AUTH-API-006)
        if (state.deleteScheduledAt() != null) {
            return new MemberEntryResponse(null, state.endingSeen(), state.subscribed(),
                    NextScreen.WITHDRAWAL_PENDING, state.deleteScheduledAt());
        }

        if (state.gameId() != null) {
            return new MemberEntryResponse(state.gameId().toString(), state.endingSeen(), state.subscribed(),
                    NextScreen.MAIN, null);
        }

        NextScreen nextScreen = state.firstEndingRecorded() && !state.subscribed()
                ? NextScreen.SUBSCRIPTION : NextScreen.CREATE_DAUGHTER;
        return new MemberEntryResponse(null, state.endingSeen(), state.subscribed(), nextScreen, null);
    }

    // 엔딩 확정 시 회원의 최초 엔딩 시각을 기록한다. (END-API-001)
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordFirstEndingIfAbsent(long memberId, Instant judgedAt) {
        repository.recordFirstEndingIfAbsent(memberId, judgedAt);
    }
}
