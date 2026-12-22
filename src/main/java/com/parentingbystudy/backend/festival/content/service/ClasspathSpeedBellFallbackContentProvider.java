package com.parentingbystudy.backend.festival.content.service;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import java.io.IOException;
import java.io.InputStream;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

// AI-API-004 연동 전 수확제 스피드벨 고정 JSON 대체 데이터를 제공한다. (FES-API-015)
@Component
public class ClasspathSpeedBellFallbackContentProvider implements SpeedBellFallbackContentProvider {

    private static final String FALLBACK_RESOURCE_PATH = "festival/speed-bell-fallback.json";
    private static final int REQUIRED_TOTAL_ROUNDS = 10;
    private static final int REQUIRED_MATCHED_ROUNDS = 5;

    private final ObjectMapper objectMapper;
    private volatile SpeedBellFallbackContent cachedContent;

    public ClasspathSpeedBellFallbackContentProvider(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public SpeedBellFallbackContent loadFallbackContent(Long matchId) {
        SpeedBellFallbackContent content = cachedContent;
        if (content == null) {
            synchronized (this) {
                content = cachedContent;
                if (content == null) {
                    content = readFallbackResource();
                    cachedContent = content;
                }
            }
        }
        return content;
    }

    private SpeedBellFallbackContent readFallbackResource() {
        ClassPathResource resource = new ClassPathResource(FALLBACK_RESOURCE_PATH);
        try (InputStream inputStream = resource.getInputStream()) {
            SpeedBellFallbackContent parsed = objectMapper.readValue(inputStream, SpeedBellFallbackContent.class);
            if (parsed == null
                    || parsed.totalRounds() != REQUIRED_TOTAL_ROUNDS
                    || parsed.rounds() == null
                    || parsed.rounds().size() != REQUIRED_TOTAL_ROUNDS) {
                throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
            }
            long matchedCount = 0;
            for (int index = 0; index < parsed.rounds().size(); index++) {
                SpeedBellFallbackContent.FallbackRound round = parsed.rounds().get(index);
                if (round == null
                        || round.roundId() == null
                        || round.roundId().isBlank()
                        || round.roundNo() != index + 1
                        || !isValidCard(round.questionCard())
                        || !isValidCard(round.answerCard())) {
                    throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
                }
                if (round.matched()) {
                    matchedCount++;
                }
            }
            if (matchedCount != REQUIRED_MATCHED_ROUNDS) {
                throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
            }
            return parsed;
        } catch (IOException ex) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }
    }

    private boolean isValidCard(SpeedBellFallbackContent.FallbackCard card) {
        return card != null
                && card.cardId() != null
                && !card.cardId().isBlank()
                && card.text() != null
                && !card.text().isBlank();
    }
}
