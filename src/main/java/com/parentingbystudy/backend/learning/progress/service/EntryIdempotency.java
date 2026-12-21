package com.parentingbystudy.backend.learning.progress.service;

import com.parentingbystudy.backend.learning.progress.dto.response.SubtopicEntryResponse;

import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.function.Supplier;

// DOC-API-014의 경로와 본문을 공통 멱등 서비스가 비교할 수 있는 입력으로 변환한다.
@Component
@RequiredArgsConstructor
public class EntryIdempotency {

    private final IdempotencyService idempotency;
    private final ObjectMapper mapper;

    public SubtopicEntryResponse execute(long memberId, String key, long gameId, long subtopicId,
                                         boolean resume, Runnable authorize, Supplier<SubtopicEntryResponse> action) {
        String operation = "POST /v1/games/%d/subtopics/%d/entries".formatted(gameId, subtopicId);
        // 본문 생략과 resume=false는 같은 요청이다. 키 누락 및 UUID 형식 검사는 공통 코드에 맡긴다.
        var result = idempotency.execute(memberId, key, true, operation,
                Map.of("gameId", gameId, "subtopicId", subtopicId), Map.of("resume", resume),
                authorize, () -> new IdempotencyResult<>(200, action.get()));

        // 재시도 시 DB에 저장된 최초 응답을 사용해야 newlyAdded가 true에서 false로 바뀌지 않는다.
        return mapper.treeToValue(result.body(), SubtopicEntryResponse.class);
    }
}
