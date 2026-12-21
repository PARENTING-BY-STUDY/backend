package com.parentingbystudy.backend.festival.content.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.ObjectMapper;

class JdbcFestivalPartEvidenceReaderTest {

    @Test
    @DisplayName("쪽 번호와 줄 번호·제목·문단 조합에 따라 명세 형식의 위치 문자열을 만든다")
    void formatsLocatorFromPageAndLines() {
        assertThat(JdbcFestivalPartEvidenceReader.formatLocator(3, 12, 12, null, null))
                .isEqualTo("p.3 · 12줄");
        assertThat(JdbcFestivalPartEvidenceReader.formatLocator(3, 12, 15, null, null))
                .isEqualTo("p.3 · 12~15줄");
        assertThat(JdbcFestivalPartEvidenceReader.formatLocator(3, null, null, "1장", 2))
                .isEqualTo("p.3");
        assertThat(JdbcFestivalPartEvidenceReader.formatLocator(null, 5, 9, "트랜잭션 격리", null))
                .isEqualTo("트랜잭션 격리 · 5~9줄");
        assertThat(JdbcFestivalPartEvidenceReader.formatLocator(null, null, null, "트랜잭션 격리", 2))
                .isEqualTo("트랜잭션 격리 · 2문단");
        assertThat(JdbcFestivalPartEvidenceReader.formatLocator(null, null, null, null, 4))
                .isEqualTo("4문단");
    }

    @Test
    @DisplayName("조회할 partIds가 비어 있으면 DB를 호출하지 않고 빈 맵을 반환한다")
    void returnsEmptyMapWhenPartIdsEmpty() {
        JdbcClient jdbcClient = mock(JdbcClient.class);
        JdbcFestivalPartEvidenceReader reader = new JdbcFestivalPartEvidenceReader(jdbcClient);

        assertThat(reader.findByMemberIdAndPartIds(10L, List.of())).isEmpty();
        assertThat(reader.findByMemberIdAndPartIds(10L, null)).isEmpty();
        verifyNoInteractions(jdbcClient);
    }

    @Test
    @DisplayName("핀포인트 고정 JSON 리소스를 정상 파싱하며 각 문제는 주장 3문장과 근거 출처를 포함한다")
    void loadsPinpointFallbackResource() {
        ClasspathPinpointFallbackContentProvider provider =
                new ClasspathPinpointFallbackContentProvider(new ObjectMapper());

        PinpointFallbackContent content = provider.loadFallbackContent(200L);

        assertThat(content.problems()).hasSize(3);
        assertThat(content.problems()).allSatisfy(problem -> {
            assertThat(problem.problemId()).isNotBlank();
            assertThat(problem.sentences()).hasSize(3);
            assertThat(problem.evidences()).isNotEmpty();
            assertThat(problem.evidences()).allSatisfy(evidence -> {
                assertThat(evidence.evidenceId()).isNotBlank();
                assertThat(evidence.excerpt()).isNotBlank();
                assertThat(evidence.source()).isNotNull();
                assertThat(evidence.source().documentId()).isNotBlank();
                assertThat(evidence.source().documentName()).isNotBlank();
                assertThat(evidence.source().locator()).isNotBlank();
                assertThat(evidence.source().sentence()).isNotBlank();
            });
        });
    }
}
