package com.parentingbystudy.backend.festival.content.service;

import java.util.List;
import java.util.Map;

public interface FestivalPartEvidenceReader {

    Map<Long, FestivalPartEvidenceSnapshot> findByMemberIdAndPartIds(Long memberId, List<Long> partIds);
}
