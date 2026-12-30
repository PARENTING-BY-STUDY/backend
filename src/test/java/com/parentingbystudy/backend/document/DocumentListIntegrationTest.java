package com.parentingbystudy.backend.document;

import com.parentingbystudy.backend.auth.service.SessionService;
import com.parentingbystudy.backend.document.dto.response.DocumentListResponse;
import com.parentingbystudy.backend.document.dto.response.DocumentListResponse.Limit;
import com.parentingbystudy.backend.document.service.DocumentListService;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 과목 목록 조회 통합 테스트 (DOC-API-001)
@SpringBootTest(properties = {
        "app.jwt.secret=doc-api-001-integration-test-secret-32bytes",
        // 쿼리 수 측정용
        "spring.jpa.properties.hibernate.generate_statistics=true"
})
@AutoConfigureMockMvc
@Import(DocumentListIntegrationTest.PostgresConfiguration.class)
class DocumentListIntegrationTest {

    // 테스트용 PostgreSQL
    @TestConfiguration(proxyBeanMethods = false)
    static class PostgresConfiguration {
        @Bean
        @ServiceConnection
        PostgreSQLContainer postgresContainer() {
            return new PostgreSQLContainer(DockerImageName.parse("pgvector/pgvector:pg17")
                    .asCompatibleSubstituteFor("postgres"));
        }
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private SessionService sessions;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private DocumentListService service;
    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private long member;

    @BeforeEach
    void setUp() {
        // 테스트마다 새 회원
        member = createMember();
    }

    // 1. 육성 중인 딸: 공개 장 수 / 소주제 수
    @Test
    void raisingDaughterShowsUnlockedChaptersOverSubtopics() throws Exception {
        addDaughter("RAISING");
        long source = addSource();
        long document = addDocument(source, "생물 1");
        readyAttempts(source);
        unlockChapters(document, addSubtopics(source, 12).subList(0, 4));

        mvc.perform(request(sessions.issue(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documents", hasSize(1)))
                .andExpect(jsonPath("$.documents[0].documentId").value(String.valueOf(document)))
                .andExpect(jsonPath("$.documents[0].title").value("생물 1"))
                .andExpect(jsonPath("$.documents[0].status").value("READY"))
                .andExpect(jsonPath("$.documents[0].locked").value(false))
                .andExpect(jsonPath("$.documents[0].progress.completed").value(4))
                .andExpect(jsonPath("$.documents[0].progress.total").value(12))
                .andExpect(jsonPath("$.limit.count").value(1))
                .andExpect(jsonPath("$.limit.max").value(1))
                .andExpect(jsonPath("$.selectionRequired").value(false));
    }

    // 2. 가출 중인 딸도 육성 중으로 봄
    @Test
    void runawayDaughterStillShowsProgress() throws Exception {
        addDaughter("RUNAWAY");
        long source = addSource();
        long document = addDocument(source, "생물 1");
        readyAttempts(source);
        unlockChapters(document, addSubtopics(source, 3).subList(0, 1));

        mvc.perform(request(sessions.issue(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documents[0].progress.completed").value(1))
                .andExpect(jsonPath("$.documents[0].progress.total").value(3));
    }

    // 3. 끝난 딸만 있음: 목록은 그대로, progress는 키만 있고 null
    @Test
    void endedDaughterOnlyKeepsListWithNullProgress() throws Exception {
        addDaughter("ENDED");
        long source = addSource();
        long document = addDocument(source, "생물 1");
        readyAttempts(source);
        unlockChapters(document, addSubtopics(source, 3));

        mvc.perform(request(sessions.issue(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documents", hasSize(1)))
                .andExpect(jsonPath("$.documents[0].status").value("READY"))
                .andExpect(nullField("$.documents[0].progress"))
                .andExpect(jsonPath("$.limit.count").value(1));
    }

    // 4. 진도 행 없음: {0, 소주제 수}, 소주제도 없으면 {0, 0}
    @Test
    void documentWithoutProgressRowShowsZeroCompleted() throws Exception {
        addDaughter("RAISING");
        long readySource = addSource();
        addDocument(readySource, "생물 1");
        readyAttempts(readySource);
        addSubtopics(readySource, 5);
        long queuedSource = addSource();
        addDocument(queuedSource, "생물 2");
        queuedAttempts(queuedSource);

        mvc.perform(request(sessions.issue(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documents[0].progress.completed").value(0))
                .andExpect(jsonPath("$.documents[0].progress.total").value(5))
                .andExpect(jsonPath("$.documents[1].status").value("QUEUED"))
                .andExpect(jsonPath("$.documents[1].progress.completed").value(0))
                .andExpect(jsonPath("$.documents[1].progress.total").value(0));
    }

    // 5. 삭제 과목 제외, 잠긴 과목 포함
    @Test
    void removedExcludedAndLockedIncluded() throws Exception {
        long kept = addReadyDocument("유지");
        long locked = addReadyDocument("잠김");
        long removed = addReadyDocument("삭제");
        jdbc.update("UPDATE tbl_member_material SET quota_locked = true WHERE material_id = ?", locked);
        jdbc.update("UPDATE tbl_member_material SET removed_at = now() WHERE material_id = ?", removed);

        mvc.perform(request(sessions.issue(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documents", hasSize(2)))
                .andExpect(jsonPath("$.documents[0].documentId").value(String.valueOf(kept)))
                .andExpect(jsonPath("$.documents[0].locked").value(false))
                .andExpect(jsonPath("$.documents[1].documentId").value(String.valueOf(locked)))
                .andExpect(jsonPath("$.documents[1].locked").value(true))
                .andExpect(jsonPath("$.limit.count").value(2));
    }

    // 5-1. 학습 완료·처리 실패 과목: 목록에는 있고 보유 수에서는 제외
    @Test
    void completedAndFailedAreListedButNotCounted() throws Exception {
        addReadyDocument("학습 중");
        long completed = addReadyDocument("학습 완료");
        jdbc.update("INSERT INTO tbl_subject_progress (material_id, completed_at) VALUES (?, now())", completed);
        long failedSource = addSource();
        addDocument(failedSource, "처리 실패");
        appliedAttempt(failedSource, "TEXT_EXTRACTION");
        failedAttempt(failedSource, "INDEXING", null);

        mvc.perform(request(sessions.issue(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documents", hasSize(3)))
                .andExpect(jsonPath("$.documents[2].status").value("FAILED"))
                .andExpect(jsonPath("$.limit.count").value(1));
    }

    // 5-2. 추가 문제 생성만 실패한 과목은 보유 수에 포함
    @Test
    void extraQuestionFailureIsStillCounted() throws Exception {
        long source = addSource();
        addDocument(source, "학습 중");
        readyAttempts(source);
        long subtopic = addSubtopics(source, 1).getFirst();
        jdbc.update("INSERT INTO tbl_subtopic_concept (subtopic_id, concept_key) VALUES (?, '광합성')", subtopic);
        failedAttempt(source, "CONTENT_GENERATION", """
                {"purpose":"EXTRA_QUESTION","requestId":"%s","subjectiveKind":"DEFINITION",
                 "subtopicId":"%d","conceptKey":"광합성"}""".formatted(UUID.randomUUID(), subtopic));

        mvc.perform(request(sessions.issue(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documents[0].status").value("READY"))
                .andExpect(jsonPath("$.limit.count").value(1));
    }

    // 6. 등록순, 같은 시각이면 과목 번호순
    @Test
    void sortedByRegisteredAtThenDocumentId() throws Exception {
        long later = addReadyDocument("나중");
        long first = addReadyDocument("먼저");
        long sameTime = addReadyDocument("같은 시각");
        setRegisteredAt(later, "2026-12-02T00:00:00Z");
        setRegisteredAt(first, "2026-12-01T00:00:00Z");
        setRegisteredAt(sameTime, "2026-12-01T00:00:00Z");

        mvc.perform(request(sessions.issue(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documents[0].documentId").value(String.valueOf(first)))
                .andExpect(jsonPath("$.documents[1].documentId").value(String.valueOf(sameTime)))
                .andExpect(jsonPath("$.documents[2].documentId").value(String.valueOf(later)));
    }

    // 7. 시도 0건 과목이 하나라도 있으면 목록 전체 500, 내부 문구 숨김
    @Test
    void anyDocumentWithoutAttemptFailsWholeList() throws Exception {
        addReadyDocument("정상");
        addDocument(addSource(), "시도 없음");

        mvc.perform(request(sessions.issue(member)))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.businessCode").value("INTERNAL_SERVER_ERROR"))
                .andExpect(content().string(not(containsString("documentId="))));
    }

    // 8. 비로그인: 401
    @Test
    void anonymousRequestIsUnauthorized() throws Exception {
        mvc.perform(get("/v1/documents"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("AUTHENTICATION_REQUIRED"));
    }

    // 9. 과목 없음: 빈 목록
    @Test
    void noDocumentsGivesEmptyList() throws Exception {
        mvc.perform(request(sessions.issue(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documents", hasSize(0)))
                .andExpect(jsonPath("$.limit.count").value(0))
                .andExpect(jsonPath("$.limit.max").value(1));
    }

    // 10. 유료 회원 과목 10개: 쿼리 수와 응답 시간 측정 (결정 f 재검토 기준 100ms)
    @Test
    void tenDocumentsQueryCountAndResponseTime() throws Exception {
        addDaughter("RAISING");
        addSubscription();
        for (int i = 1; i <= 10; i++) {
            long source = addSource();
            long document = addDocument(source, "과목 " + i);
            readyAttempts(source);
            unlockChapters(document, addSubtopics(source, 12).subList(0, 4));
        }

        // 쿼리 수: Service만 호출해 인증 쿼리를 뺌
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();
        DocumentListResponse response = service.getDocuments(member);
        long queryCount = statistics.getPrepareStatementCount();

        // 응답 시간: 워밍업 1회 뒤 5회
        String token = sessions.issue(member);
        mvc.perform(request(token)).andExpect(status().isOk());
        long[] millis = new long[5];
        for (int i = 0; i < millis.length; i++) {
            long started = System.nanoTime();
            mvc.perform(request(token)).andExpect(status().isOk());
            millis[i] = (System.nanoTime() - started) / 1_000_000;
        }
        Arrays.sort(millis);
        // 환경마다 달라 단정하지 않고 출력만 함 (결과 XML system-out에 남음)
        System.out.printf("DOC-API-001 과목 10개: 쿼리 수=%d, 응답 시간(ms) 중앙값=%d 최대=%d 전체=%s%n",
                queryCount, millis[2], millis[4], Arrays.toString(millis));

        assertThat(response.documents()).hasSize(10);
        assertThat(response.limit()).isEqualTo(new Limit(10, 10));
        // 딸 1 + 목록 1 + 과목별 최근 시도 10 + 보유 수 1 + 구독 1
        assertThat(queryCount).isEqualTo(14);
    }

    private MockHttpServletRequestBuilder request(String token) {
        return get("/v1/documents").header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    // 키는 있고 값만 null
    private static ResultMatcher nullField(String path) {
        return result -> {
            jsonPath(path).hasJsonPath().match(result);
            jsonPath(path).value(nullValue()).match(result);
        };
    }

    private long createMember() {
        return jdbc.queryForObject("""
                INSERT INTO tbl_member (nickname, terms_agreed_at, privacy_agreed_at, free_hint_next_reset_at)
                VALUES (?, now(), now(), now()) RETURNING member_id
                """, Long.class, UUID.randomUUID().toString().substring(0, 12));
    }

    private void addDaughter(String lifecycleState) {
        jdbc.update("""
                INSERT INTO tbl_daughter (member_id, daughter_name, birth_month, birth_day, lifecycle_state)
                VALUES (?, '딸', 3, 15, ?)
                """, member, lifecycleState);
    }

    // 지금 유효한 구독 기간
    private void addSubscription() {
        jdbc.update("""
                INSERT INTO tbl_subscription_period (member_id, starts_at, ends_at)
                VALUES (?, now() - interval '1 day', now() + interval '1 day')
                """, member);
    }

    // 과목마다 다른 원본 (uq_16_1)
    private long addSource() {
        return jdbc.queryForObject("""
                INSERT INTO tbl_source (content_hash, file_format, size_bytes)
                VALUES (repeat(md5(?), 2), 'TXT', 100) RETURNING source_id
                """, Long.class, UUID.randomUUID().toString());
    }

    private long addDocument(long source, String title) {
        return jdbc.queryForObject("""
                INSERT INTO tbl_member_material (member_id, source_id, material_name)
                VALUES (?, ?, ?) RETURNING material_id
                """, Long.class, member, source, title);
    }

    // 원본·과목·READY 시도를 한 번에
    private long addReadyDocument(String title) {
        long source = addSource();
        long document = addDocument(source, title);
        readyAttempts(source);
        return document;
    }

    private void setRegisteredAt(long document, String registeredAt) {
        jdbc.update("UPDATE tbl_member_material SET registered_at = CAST(? AS timestamptz) WHERE material_id = ?",
                registeredAt, document);
    }

    // READY: 마지막 단계 완료까지 반영
    private void readyAttempts(long source) {
        appliedAttempt(source, "TEXT_EXTRACTION");
        appliedAttempt(source, "CONTENT_GENERATION");
    }

    // QUEUED: 업로드 직후 첫 색인 대기
    private void queuedAttempts(long source) {
        appliedAttempt(source, "TEXT_EXTRACTION");
        jdbc.update("""
                INSERT INTO tbl_source_processing_attempt (source_id, stage_code, attempt_no, status_code)
                VALUES (?, 'INDEXING', 1, 'PENDING')
                """, source);
    }

    private void appliedAttempt(long source, String stage) {
        jdbc.update("""
                INSERT INTO tbl_source_processing_attempt
                    (source_id, stage_code, attempt_no, status_code, finished_at, applied_at)
                VALUES (?, ?, 1, 'COMPLETED', now(), now())
                """, source, stage);
    }

    private void failedAttempt(long source, String stage, String validationResult) {
        jdbc.update("""
                INSERT INTO tbl_source_processing_attempt
                    (source_id, stage_code, attempt_no, status_code, validation_result, failure_code,
                     failure_reason, finished_at, applied_at)
                VALUES (?, ?, 2, 'FAILED', ?, 'AI_SERVICE_UNAVAILABLE', '테스트 실패', now(), now())
                """, source, stage, validationResult);
    }

    private List<Long> addSubtopics(long source, int count) {
        List<Long> subtopics = new ArrayList<>();
        for (int sortNo = 1; sortNo <= count; sortNo++) {
            subtopics.add(jdbc.queryForObject("""
                    INSERT INTO tbl_subtopic (source_id, subtopic_title, sort_no)
                    VALUES (?, ?, ?) RETURNING subtopic_id
                    """, Long.class, source, "소주제 " + sortNo, sortNo));
        }
        return subtopics;
    }

    // 진도 행을 만들고 주어진 소주제의 장을 공개
    private void unlockChapters(long document, List<Long> subtopics) {
        long progress = jdbc.queryForObject("""
                INSERT INTO tbl_subject_progress (material_id) VALUES (?) RETURNING progress_id
                """, Long.class, document);
        for (long subtopic : subtopics) {
            jdbc.update("INSERT INTO tbl_chapter_unlock (progress_id, subtopic_id) VALUES (?, ?)",
                    progress, subtopic);
        }
    }
}