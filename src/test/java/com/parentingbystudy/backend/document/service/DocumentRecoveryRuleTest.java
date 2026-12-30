package com.parentingbystudy.backend.document.service;

import com.parentingbystudy.backend.document.dto.response.DocumentProcessingStatusResponse.RecoveryAction;
import com.parentingbystudy.backend.document.entity.SourceProcessingStage;
import com.parentingbystudy.backend.document.entity.SourceProcessingStatus;
import com.parentingbystudy.backend.document.repository.DocumentStatusQueryRepository.LatestAttempt;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

// 최종 실패한 자료의 조치 판정 단위 테스트 (DOC-API-017, DOC-API-003)
class DocumentRecoveryRuleTest {

    // 1. 파일을 바꿔야 하는 실패
    @ParameterizedTest
    @CsvSource({
            "INDEXING, AI_INPUT_UNPROCESSABLE, 1",
            "CONCEPT_EXTRACTION, AI_INPUT_UNPROCESSABLE, 2",
            "CONCEPT_EXTRACTION, AI_INPUT_UNPROCESSABLE, 3"
    })
    void replacesFile(SourceProcessingStage stage, String failureCode, long failureCount) {
        assertThat(decide(stage, failureCode, failureCount)).isEqualTo(RecoveryAction.REPLACE_FILE);
    }

    // 2. 같은 원본으로 다시 시도할 수 있는 실패 (빈 값: 저장된 실패 코드 없음)
    @ParameterizedTest
    @CsvSource({
            "CONCEPT_EXTRACTION, AI_INPUT_UNPROCESSABLE, 1",
            "CURRICULUM, AI_INPUT_UNPROCESSABLE, 4",
            "CONTENT_GENERATION, AI_INPUT_UNPROCESSABLE, 4",
            "INDEXING, AI_SERVICE_UNAVAILABLE, 4",
            "INDEXING, DOCUMENT_NOT_FOUND, 1",
            "INDEXING, INTERNAL_SERVER_ERROR, 1",
            "CONTENT_GENERATION, DATABASE_UNAVAILABLE, 4",
            "INDEXING, , 0"
    })
    void retries(SourceProcessingStage stage, String failureCode, long failureCount) {
        assertThat(decide(stage, failureCode, failureCount)).isEqualTo(RecoveryAction.RETRY);
    }

    // 최종 실패한 시도의 판정 결과
    private static RecoveryAction decide(SourceProcessingStage stage, String failureCode, long failureCount) {
        return DocumentRecoveryRule.decide(new LatestAttempt(
                stage, SourceProcessingStatus.FAILED, 1, true, failureCode, false, failureCount));
    }
}
