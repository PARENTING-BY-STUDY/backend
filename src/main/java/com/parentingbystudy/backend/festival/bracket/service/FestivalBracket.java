package com.parentingbystudy.backend.festival.bracket.service;

import com.parentingbystudy.backend.festival.bracket.entity.BracketRound;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalEntrant;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatch;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatchSide;
import com.parentingbystudy.backend.festival.result.entity.FestivalPlace;
import java.util.List;
import java.util.Map;

// 수확제 대진 생성·진행·조회 결과를 담는 내부 스냅샷
public record FestivalBracket(
        Long festivalId,
        BracketRound currentRound,
        List<FestivalEntrant> entrants,
        List<FestivalMatch> matches,
        Map<Long, List<FestivalMatchSide>> sidesByMatchId,
        FestivalPlace finalPlace
) {
}
