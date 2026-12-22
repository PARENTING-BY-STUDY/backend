package com.parentingbystudy.backend.festival.content.service;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import java.io.IOException;
import java.io.InputStream;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

// AI-API-004 연동 전 수확제 핀포인트 고정 JSON 대체 데이터를 제공한다. (FES-API-014)
@Component
public class ClasspathPinpointFallbackContentProvider implements PinpointFallbackContentProvider {

    private static final String FALLBACK_RESOURCE_PATH = "festival/pinpoint-fallback.json";

    private final ObjectMapper objectMapper;
    private volatile PinpointFallbackContent cachedContent;

    public ClasspathPinpointFallbackContentProvider(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public PinpointFallbackContent loadFallbackContent(Long matchId) {
        PinpointFallbackContent content = cachedContent;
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

    private PinpointFallbackContent readFallbackResource() {
        ClassPathResource resource = new ClassPathResource(FALLBACK_RESOURCE_PATH);
        try (InputStream inputStream = resource.getInputStream()) {
            PinpointFallbackContent parsed = objectMapper.readValue(inputStream, PinpointFallbackContent.class);
            if (parsed == null || parsed.problems() == null || parsed.problems().isEmpty()) {
                throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
            }
            for (PinpointFallbackContent.FallbackProblem problem : parsed.problems()) {
                if (problem == null
                        || problem.sentences() == null
                        || problem.sentences().size() != 3
                        || problem.evidences() == null
                        || problem.evidences().isEmpty()
                        || problem.answer() == null
                        || problem.answer().sentenceId() == null
                        || problem.answer().sentenceId().isBlank()
                        || problem.answer().evidenceId() == null
                        || problem.answer().evidenceId().isBlank()
                        || problem.answer().explanation() == null
                        || problem.answer().explanation().isBlank()) {
                    throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
                }
                boolean validAnswerSentence = problem.sentences().stream()
                        .anyMatch(sentence -> problem.answer().sentenceId().equals(sentence.sentenceId()));
                boolean validAnswerEvidence = problem.evidences().stream()
                        .anyMatch(evidence -> problem.answer().evidenceId().equals(evidence.evidenceId()));
                if (!validAnswerSentence || !validAnswerEvidence) {
                    throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
                }
            }
            return parsed;
        } catch (IOException ex) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }
    }
}
