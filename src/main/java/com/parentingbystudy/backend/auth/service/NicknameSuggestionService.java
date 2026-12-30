package com.parentingbystudy.backend.auth.service;

import com.parentingbystudy.backend.auth.dto.response.NicknameSuggestionResponse;
import com.parentingbystudy.backend.member.repository.MemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

@Service
@RequiredArgsConstructor
public class NicknameSuggestionService {

    private static final int SUGGESTION_LIMIT = 2;
    private static final int NUMBERED_CANDIDATE_COUNT = 8;
    private static final List<String> BASE_NICKNAMES = List.of(
            "달빛아빠", "수확제아빠", "햇살아빠", "별빛아빠", "구름아빠", "노을아빠",
            "바람아빠", "은하수아빠", "해바라기아빠", "민들레아빠", "벚꽃아빠", "단풍아빠",
            "책갈피아빠", "연필아빠", "이야기아빠", "공책아빠", "도서관아빠", "별자리아빠",
            "반딧불아빠", "다람쥐아빠", "고슴도치아빠", "종달새아빠", "숲길아빠", "소풍아빠",
            "초록잎아빠", "새벽별아빠", "솔방울아빠", "산책아빠", "동화책아빠", "밤하늘아빠");

    private final MemberRepository memberRepository;

    @Transactional(readOnly = true)
    public NicknameSuggestionResponse getSuggestions() {
        List<String> candidates = new ArrayList<>(BASE_NICKNAMES);
        Collections.shuffle(candidates);

        // 기본 후보가 이미 사용 중일 때를 대비해 숫자가 붙은 후보도 한 번에 조회한다. (AUTH-API-002)
        String baseNickname = candidates.getFirst();
        ThreadLocalRandom.current().ints(NUMBERED_CANDIDATE_COUNT, 100_000, 1_000_000)
                .distinct()
                .mapToObj(number -> baseNickname + number)
                .forEach(candidates::add);

        var takenNicknames = memberRepository.findTakenNicknames(candidates);
        List<String> suggestions = candidates.stream()
                .filter(candidate -> !takenNicknames.contains(candidate))
                .limit(SUGGESTION_LIMIT)
                .toList();
        return new NicknameSuggestionResponse(suggestions);
    }
}
