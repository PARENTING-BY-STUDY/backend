package com.parentingbystudy.backend.festival.content.service;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import java.io.IOException;
import java.io.InputStream;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

// AI-API-004 연동 전 수확제 스피드 빙고 고정 JSON 대체 데이터를 제공한다. (FES-API-013)
@Component
public class ClasspathSpeedBingoFallbackContentProvider implements SpeedBingoFallbackContentProvider {

    private static final String FALLBACK_RESOURCE_PATH = "festival/speed-bingo-fallback.json";

    private final ObjectMapper objectMapper;
    private volatile SpeedBingoFallbackContent cachedContent;

    public ClasspathSpeedBingoFallbackContentProvider(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public SpeedBingoFallbackContent loadFallbackContent(Long matchId) {
        SpeedBingoFallbackContent content = cachedContent;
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

    private SpeedBingoFallbackContent readFallbackResource() {
        ClassPathResource resource = new ClassPathResource(FALLBACK_RESOURCE_PATH);
        try (InputStream inputStream = resource.getInputStream()) {
            SpeedBingoFallbackContent parsed = objectMapper.readValue(inputStream, SpeedBingoFallbackContent.class);
            if (parsed == null || parsed.cells() == null || parsed.rounds() == null || parsed.rounds().isEmpty()) {
                throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
            }
            return parsed;
        } catch (IOException ex) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }
    }
}
