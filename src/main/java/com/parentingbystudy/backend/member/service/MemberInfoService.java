package com.parentingbystudy.backend.member.service;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.member.dto.response.MemberInfoResponse;
import com.parentingbystudy.backend.member.dto.response.MemberInfoResponse.Plan;
import com.parentingbystudy.backend.member.repository.MemberInfoRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneId;

@Service
@RequiredArgsConstructor
public class MemberInfoService {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private final MemberInfoRepository repository;
    private final Clock clock;

    @Transactional(readOnly = true)
    public MemberInfoResponse getMemberInfo(long memberId) {
        var member = repository.findByMemberId(memberId, clock.instant())
                .orElseThrow(() -> new BusinessException(ErrorCode.AUTH_TOKEN_INVALID));

        OffsetDateTime endsAt = member.subscriptionEndsAt();
        if (endsAt == null) {
            return new MemberInfoResponse(member.email(), member.nickname(), Plan.FREE, null);
        }
        return new MemberInfoResponse(member.email(), member.nickname(), Plan.SUBSCRIBED,
                endsAt.atZoneSameInstant(SEOUL).toOffsetDateTime());
    }
}
