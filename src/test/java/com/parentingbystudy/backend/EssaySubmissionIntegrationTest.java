package com.parentingbystudy.backend;

import com.parentingbystudy.backend.activity.quiz.dto.request.EssayAnswerRequest;
import com.parentingbystudy.backend.activity.quiz.service.EssayAnswerPreparationService;
import com.parentingbystudy.backend.activity.quiz.service.EssayAnswerResultService;
import com.parentingbystudy.backend.activity.quiz.service.EssayAnswerService;
import com.parentingbystudy.backend.activity.quiz.service.EssayGradingRecoveryService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.integration.ai.client.EssayGradingClient;
import com.parentingbystudy.backend.integration.ai.dto.EssayGradingRequest;
import com.parentingbystudy.backend.integration.ai.dto.EssayGradingResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@SpringBootTest(properties = "app.jwt.secret=act005-essay-integration-test-secret-32bytes")
@Import(TestcontainersConfiguration.class)
@Sql({"/act004-answer-data.sql", "/act005-answer-data.sql"})
class EssaySubmissionIntegrationTest {

    private static final long MEMBER = 4101L;
    private static final long GAME = 4201L;
    private static final long SLOT = 4801L;
    private static final long QUESTION = 4951L;
    private static final String ANSWER = "각 행을 고유하게 식별한다.";

    @Autowired
    private EssayAnswerService service;

    @Autowired
    private EssayAnswerPreparationService preparation;

    @Autowired
    private EssayGradingRecoveryService recovery;

    @Autowired
    private EssayAnswerResultService results;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper mapper;

    // DB와 트랜잭션은 실제로 사용하고 AI 서버 응답만 대체한다.
    @MockitoBean
    private EssayGradingClient ai;

    private EssayAnswerService.SubmissionResult submit(UUID key, String answer) {
        return service.submitAnswer(
                MEMBER, GAME, SLOT, QUESTION, key.toString(), new EssayAnswerRequest(answer));
    }

    private String basis() {
        return jdbc.queryForObject("""
                SELECT grading_basis FROM tbl_slot_question
                WHERE slot_question_id = ?
                """, String.class, QUESTION);
    }

    private String state() {
        return jdbc.queryForObject("""
                SELECT answer_state FROM tbl_slot_question
                WHERE slot_question_id = ?
                """, String.class, QUESTION);
    }

    private String writtenAnswer() {
        return jdbc.queryForObject("""
                SELECT written_answer FROM tbl_slot_question
                WHERE slot_question_id = ?
                """, String.class, QUESTION);
    }

    private void assertConflict(Runnable action, ErrorCode expected) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(BusinessException.class,
                        exception -> assertThat(exception.getErrorCode()).isEqualTo(expected));
    }

    // 첫 요청이 AI 응답을 기다리는 동안 동일 요청과 다른 키의 중복 제출을 시도한다.
    @Test
    void startsOnlyOneGradingWhileFirstCallIsRunning() throws Exception {
        UUID key = UUID.randomUUID();
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);

        when(ai.grade(any(EssayGradingRequest.class))).thenAnswer(invocation -> {
            // AI 호출에 진입하기 전에 접수 트랜잭션이 끝났는지 검증한다.
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            entered.countDown();
            if (!release.await(10, TimeUnit.SECONDS)) {
                throw new AssertionError("채점 테스트가 제한 시간 안에 종료되지 않았습니다.");
            }
            return new EssayGradingResponse("4951", true, "고유 식별을 설명함");
        });

        try (var executor = Executors.newSingleThreadExecutor()) {
            var first = executor.submit(() -> submit(key, ANSWER));
            try {
                assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();

                // 다른 트랜잭션에서 최초 접수 내용이 이미 조회돼야 한다.
                assertThat(writtenAnswer()).isEqualTo(ANSWER);
                assertThat(state()).isNull();

                assertConflict(() -> submit(key, ANSWER),
                        ErrorCode.ANSWER_ALREADY_SUBMITTED);
                assertConflict(() -> submit(UUID.randomUUID(), ANSWER),
                        ErrorCode.ANSWER_ALREADY_SUBMITTED);
                assertConflict(() -> submit(key, "변경된 답안"),
                        ErrorCode.IDEMPOTENCY_KEY_REUSED);
            } finally {
                release.countDown();
            }

            assertThat(first.get(10, TimeUnit.SECONDS))
                    .isInstanceOf(EssayAnswerService.GradedAnswer.class);
        }

        verify(ai, times(1)).grade(any(EssayGradingRequest.class));
    }

    // 임시 장애를 전달한 뒤 DB에 재시도 대기와 원래 제출 정보가 남는지 확인한다.
    @Test
    void preservesOriginalAnswerAndRetriesAfter503() {
        UUID key = UUID.randomUUID();
        var snapshot = mapper.readTree(basis()).path("gradingSnapshot");

        when(ai.grade(any(EssayGradingRequest.class)))
                .thenThrow(new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE))
                .thenReturn(new EssayGradingResponse("4951", true, "고유 식별을 설명함"));

        assertConflict(() -> submit(key, ANSWER), ErrorCode.AI_SERVICE_UNAVAILABLE);

        assertThat(state()).isEqualTo("RETRY_PENDING");
        assertThat(writtenAnswer()).isEqualTo(ANSWER);

        var saved = mapper.readTree(basis());
        assertThat(saved.path("submissionRequestId").asString()).isEqualTo(key.toString());
        assertThat(saved.path("gradingSnapshot")).isEqualTo(snapshot);

        assertThat(jdbc.queryForObject("""
                SELECT status_code FROM tbl_action_slot WHERE slot_id = ?
                """, String.class, SLOT)).isEqualTo("IN_PROGRESS");

        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM tbl_action_result WHERE slot_id = ?
                """, Integer.class, SLOT)).isZero();

        // 다른 키 또는 변경된 본문으로는 재시도할 수 없다.
        assertConflict(() -> submit(key, "바꾼 답안"),
                ErrorCode.IDEMPOTENCY_KEY_REUSED);
        assertConflict(() -> submit(UUID.randomUUID(), ANSWER),
                ErrorCode.ANSWER_ALREADY_SUBMITTED);

        var retried = submit(key, ANSWER);
        assertThat(retried).isInstanceOf(EssayAnswerService.GradedAnswer.class);
        assertThat(writtenAnswer()).isEqualTo(ANSWER);
        verify(ai, times(2)).grade(any(EssayGradingRequest.class));
    }

    // 같은 회원이 최초 요청 키를 다른 문항에도 쓰면 AI 채점 전에 충돌한다.
    @Test
    void rejectsSameKeyOnAnotherQuestionAfterFirstCommit() {
        UUID key = UUID.randomUUID();
        when(ai.grade(any(EssayGradingRequest.class)))
                .thenThrow(new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE));

        assertConflict(() -> submit(key, ANSWER), ErrorCode.AI_SERVICE_UNAVAILABLE);

        // 최초 접수 트랜잭션이 끝난 뒤에도 다른 행동칸에는 같은 키를 쓸 수 없다.
        assertConflict(() -> service.submitAnswer(
                        MEMBER, GAME, 4803L, 4999L, key.toString(), new EssayAnswerRequest(ANSWER)),
                ErrorCode.IDEMPOTENCY_KEY_REUSED);

        verify(ai, times(1)).grade(any(EssayGradingRequest.class));
    }

    // 다른 회원이 같은 UUID를 사용해도 각자의 문항은 별도로 처리한다.
    @Test
    void permitsSameKeyForAnotherMember() {
        UUID key = UUID.randomUUID();
        when(ai.grade(any(EssayGradingRequest.class))).thenAnswer(invocation -> {
            EssayGradingRequest request = invocation.getArgument(0);
            return new EssayGradingResponse(request.questionId(), true, "정답");
        });

        submit(key, ANSWER);
        service.submitAnswer(4102L, 4202L, 4802L, 4954L,
                key.toString(), new EssayAnswerRequest(ANSWER));

        verify(ai, times(2)).grade(any(EssayGradingRequest.class));
    }

    // AI 성공 후 결과 저장이 롤백돼도 먼저 보존한 판정으로 재개한다.
    @Test
    void reusesStoredGradeAfterResultRollback() {
        UUID key = UUID.randomUUID();
        when(ai.grade(any(EssayGradingRequest.class)))
                .thenReturn(new EssayGradingResponse("4951", true, "고유하게 식별함"));

        var first = (EssayAnswerService.GradedAnswer) submit(key, ANSWER);
        var transaction = new TransactionTemplate(transactionManager);

        // 실제 문항과 스탯을 반영한 뒤 강제로 롤백해 저장 실패를 재현한다.
        transaction.executeWithoutResult(status -> {
            var applied = results.apply(
                    MEMBER, GAME, SLOT, QUESTION, key, ANSWER, first.grade());
            assertThat(applied.correct()).isTrue();
            status.setRollbackOnly();
        });

        assertThat(state()).isNull();
        assertThat(mapper.readTree(basis()).path("pendingEssayGrade").isObject()).isTrue();

        var second = (EssayAnswerService.GradedAnswer) submit(key, ANSWER);

        assertThat(second.grade()).isEqualTo(first.grade());
        verify(ai, times(1)).grade(any(EssayGradingRequest.class));
    }

    // 접수만 커밋된 후 기존 실행이 종료된 상황을 별도 복구 절차로 재현한다.
    @Test
    void restoresInterruptedSubmissionAfterConfirmedStop() {
        UUID key = UUID.randomUUID();
        preparation.prepare(MEMBER, GAME, SLOT, QUESTION,
                key.toString(), new EssayAnswerRequest(ANSWER));

        assertThat(writtenAnswer()).isEqualTo(ANSWER);
        assertThat(state()).isNull();
        verifyNoInteractions(ai);

        // 테스트에서 이전 호출자가 더 이상 실행되지 않는다는 사실을 알고 복구한다.
        recovery.recoverInterruptedGrading(
                MEMBER, GAME, SLOT, QUESTION, key, ANSWER);
        assertThat(state()).isEqualTo("RETRY_PENDING");

        when(ai.grade(any(EssayGradingRequest.class)))
                .thenReturn(new EssayGradingResponse("4951", true, "정답"));

        submit(key, ANSWER);

        verify(ai, times(1)).grade(any(EssayGradingRequest.class));
    }

    // 빈 답안은 AI 호출 없이 오답으로 판정하고 최초 답안을 그대로 보관한다.
    @Test
    void preservesEmptyAnswerWithoutAi() {
        var result = (EssayAnswerService.GradedAnswer) submit(UUID.randomUUID(), "");

        assertThat(result.grade().status()).isEqualTo(EssayAnswerService.GradingStatus.INCORRECT);
        assertThat(writtenAnswer()).isEmpty();
        verifyNoInteractions(ai);
    }
}
