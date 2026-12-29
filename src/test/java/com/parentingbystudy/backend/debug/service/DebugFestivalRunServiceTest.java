package com.parentingbystudy.backend.debug.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;

import com.parentingbystudy.backend.daughter.core.entity.DaughterLifecycleState;
import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.daughter.core.service.DaughterService.DaughterState;
import com.parentingbystudy.backend.debug.dto.request.DebugFestivalRunRequest;
import com.parentingbystudy.backend.debug.entity.DebugAdjustment;
import com.parentingbystudy.backend.debug.repository.DebugAdjustmentRepository;
import com.parentingbystudy.backend.festival.bracket.service.FestivalBracketService;
import com.parentingbystudy.backend.festival.content.service.FestivalContentGenerationStarter;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.entity.FestivalState;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.festival.core.service.FestivalStartService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@ExtendWith(MockitoExtension.class)
class DebugFestivalRunServiceTest {

    private static final long MEMBER_ID = 1L;
    private static final long GAME_ID = 11L;
    private static final Instant FIXED_NOW = Instant.parse("2026-12-23T05:00:00Z");

    @Mock
    private DaughterService daughterService;

    @Mock
    private FestivalRepository festivalRepository;

    @Mock
    private FestivalBracketService festivalBracketService;

    @Mock
    private FestivalContentGenerationStarter contentGenerationStarter;

    @Mock
    private DebugAdjustmentRepository adjustmentRepository;

    @Mock
    private IdempotencyService idempotencyService;

    @Mock
    private ResourceAccessService resourceAccessService;

    private ObjectMapper mapper;
    private DebugFestivalRunService service;

    @BeforeEach
    void setUp() {
        mapper = new ObjectMapper();
        service = new DebugFestivalRunService(
                daughterService,
                festivalRepository,
                new FestivalStartService(festivalRepository, festivalBracketService, contentGenerationStarter),
                adjustmentRepository,
                idempotencyService,
                resourceAccessService,
                mapper,
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC)
        );
    }

    private void stubIdempotencyPassThrough() {
        given(idempotencyService.execute(
                anyLong(), any(), anyBoolean(), anyString(), any(), any(), any(Runnable.class), any()
        )).willAnswer(invocation -> {
            Runnable authorize = invocation.getArgument(6);
            authorize.run();
            @SuppressWarnings("unchecked")
            Supplier<IdempotencyResult<?>> action = invocation.getArgument(7);
            IdempotencyResult<?> raw = action.get();
            JsonNode body = raw.body() == null ? null : mapper.valueToTree(raw.body());
            return new IdempotencyResult<>(raw.statusCode(), body, raw.headers());
        });
    }

    @Test
    @DisplayName("10월 육성 중인 딸의 수확제를 처음 실행하면 대진·문항 생성과 디버그 이력을 함께 저장한다")
    void startsNewFestivalRunAndRecordsAudit() {
        UUID key = UUID.randomUUID();
        DebugFestivalRunRequest request = new DebugFestivalRunRequest(FestivalEventKind.PINPOINT);
        stubIdempotencyPassThrough();

        given(adjustmentRepository.tryLockRequest(key)).willReturn(true);
        given(adjustmentRepository.findByRequestId(key)).willReturn(Optional.empty());
        given(daughterService.getDaughterForUpdate(MEMBER_ID, GAME_ID))
                .willReturn(new DaughterState((short) 2, (short) 10, DaughterLifecycleState.RAISING, (short) 20));
        given(festivalRepository.findByDaughterIdAndGameYearForUpdate(GAME_ID, 2))
                .willReturn(Optional.empty());
        given(festivalRepository.saveAndFlush(any(Festival.class)))
                .willAnswer(invocation -> ((Festival) invocation.getArgument(0)).withFestivalId(100L));
        given(contentGenerationStarter.startGeneration(100L, GAME_ID, 2, FestivalEventKind.PINPOINT))
                .willReturn(FestivalContentState.PROCESSING);
        given(festivalRepository.save(any(Festival.class)))
                .willAnswer(invocation -> invocation.getArgument(0));

        IdempotencyResult<JsonNode> result = service.runFestival(MEMBER_ID, GAME_ID, key.toString(), request);

        assertThat(result.statusCode()).isEqualTo(200);
        assertThat(result.body().get("eventKind").stringValue()).isEqualTo("PINPOINT");
        assertThat(result.body().get("status").stringValue()).isEqualTo("IN_PROGRESS");

        then(festivalBracketService).should().generateBracket(100L);
        then(contentGenerationStarter).should().startGeneration(100L, GAME_ID, 2, FestivalEventKind.PINPOINT);

        ArgumentCaptor<DebugAdjustment> captor = ArgumentCaptor.forClass(DebugAdjustment.class);
        then(adjustmentRepository).should().save(captor.capture());
        DebugAdjustment savedAudit = captor.getValue();
        assertThat(savedAudit.getDaughterId()).isEqualTo(GAME_ID);
        assertThat(savedAudit.getFieldCode()).isEqualTo("FESTIVAL_RUN");
        assertThat(savedAudit.getBeforeValue()).isNull();
        assertThat(savedAudit.getRequestId()).isEqualTo(key);
        assertThat(savedAudit.getAdjustedAt()).isEqualTo(FIXED_NOW);

        JsonNode after = mapper.readTree(savedAudit.getAfterValue());
        assertThat(after.get("festivalId").longValue()).isEqualTo(100L);
        assertThat(after.get("year").intValue()).isEqualTo(2);
        assertThat(after.get("eventKind").stringValue()).isEqualTo("PINPOINT");
        assertThat(after.get("festivalState").stringValue()).isEqualTo("IN_PROGRESS");
        assertThat(after.get("contentState").stringValue()).isEqualTo("PROCESSING");

        JsonNode responseBody = mapper.readTree(savedAudit.getResponseBody());
        assertThat(responseBody.get("eventKind").stringValue()).isEqualTo("PINPOINT");
        assertThat(responseBody.get("status").stringValue()).isEqualTo("IN_PROGRESS");
    }

    @Test
    @DisplayName("같은 해 기존 수확제 기록이 있으면 삭제 후 새 종목으로 교체하고 before_value에 이전 상태를 기록한다")
    void replacesExistingFestivalAndRecordsBeforeSnapshot() {
        UUID key = UUID.randomUUID();
        DebugFestivalRunRequest request = new DebugFestivalRunRequest(FestivalEventKind.SPEED_BELL);
        stubIdempotencyPassThrough();

        Festival existing = Festival.startSelection(GAME_ID, 3, FestivalEventKind.SPEED_BINGO, FestivalContentState.COMPLETED)
                .complete()
                .withFestivalId(55L);

        given(adjustmentRepository.tryLockRequest(key)).willReturn(true);
        given(adjustmentRepository.findByRequestId(key)).willReturn(Optional.empty());
        given(daughterService.getDaughterForUpdate(MEMBER_ID, GAME_ID))
                .willReturn(new DaughterState((short) 3, (short) 10, DaughterLifecycleState.RAISING, (short) 10));
        given(festivalRepository.findByDaughterIdAndGameYearForUpdate(GAME_ID, 3))
                .willReturn(Optional.of(existing));
        given(festivalRepository.saveAndFlush(any(Festival.class)))
                .willAnswer(invocation -> ((Festival) invocation.getArgument(0)).withFestivalId(56L));
        given(contentGenerationStarter.startGeneration(56L, GAME_ID, 3, FestivalEventKind.SPEED_BELL))
                .willReturn(FestivalContentState.PROCESSING);
        given(festivalRepository.save(any(Festival.class)))
                .willAnswer(invocation -> invocation.getArgument(0));

        IdempotencyResult<JsonNode> result = service.runFestival(MEMBER_ID, GAME_ID, key.toString(), request);

        assertThat(result.statusCode()).isEqualTo(200);
        assertThat(result.body().get("eventKind").stringValue()).isEqualTo("SPEED_BELL");
        assertThat(result.body().get("status").stringValue()).isEqualTo("IN_PROGRESS");

        then(festivalRepository).should().delete(existing);
        then(festivalRepository).should().flush();
        then(festivalBracketService).should().generateBracket(56L);

        ArgumentCaptor<DebugAdjustment> captor = ArgumentCaptor.forClass(DebugAdjustment.class);
        then(adjustmentRepository).should().save(captor.capture());
        JsonNode before = mapper.readTree(captor.getValue().getBeforeValue());
        assertThat(before.get("festivalId").longValue()).isEqualTo(55L);
        assertThat(before.get("eventKind").stringValue()).isEqualTo("SPEED_BINGO");
        assertThat(before.get("festivalState").stringValue()).isEqualTo("COMPLETED");
        assertThat(before.get("contentState").stringValue()).isEqualTo("COMPLETED");
    }

    @Test
    @DisplayName("10월이 아닌 달에는 409 FESTIVAL_NOT_OPEN을 던진다")
    void rejectsWhenNotOctober() {
        UUID key = UUID.randomUUID();
        DebugFestivalRunRequest request = new DebugFestivalRunRequest(FestivalEventKind.PINPOINT);
        stubIdempotencyPassThrough();

        given(adjustmentRepository.tryLockRequest(key)).willReturn(true);
        given(adjustmentRepository.findByRequestId(key)).willReturn(Optional.empty());
        given(daughterService.getDaughterForUpdate(MEMBER_ID, GAME_ID))
                .willReturn(new DaughterState((short) 1, (short) 9, DaughterLifecycleState.RAISING, (short) 0));

        assertThatThrownBy(() -> service.runFestival(MEMBER_ID, GAME_ID, key.toString(), request))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FESTIVAL_NOT_OPEN);

        then(adjustmentRepository).should(never()).save(any());
    }

    @Test
    @DisplayName("가출 중인 딸은 명세 문구와 함께 409 DAUGHTER_RUNAWAY를 던진다")
    void rejectsWhenRunaway() {
        UUID key = UUID.randomUUID();
        DebugFestivalRunRequest request = new DebugFestivalRunRequest(FestivalEventKind.PINPOINT);
        stubIdempotencyPassThrough();

        given(adjustmentRepository.tryLockRequest(key)).willReturn(true);
        given(adjustmentRepository.findByRequestId(key)).willReturn(Optional.empty());
        given(daughterService.getDaughterForUpdate(MEMBER_ID, GAME_ID))
                .willReturn(new DaughterState((short) 1, (short) 10, DaughterLifecycleState.RUNAWAY, (short) 100));

        assertThatThrownBy(() -> service.runFestival(MEMBER_ID, GAME_ID, key.toString(), request))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException businessException = (BusinessException) ex;
                    assertThat(businessException.getErrorCode()).isEqualTo(ErrorCode.DAUGHTER_RUNAWAY);
                    assertThat(businessException.getMessage()).isEqualTo("가출 중에는 수확제를 진행할 수 없습니다.");
                });
    }

    @Test
    @DisplayName("육성이 끝난 딸은 409 GAME_ENDED를 던진다")
    void rejectsWhenEnded() {
        UUID key = UUID.randomUUID();
        DebugFestivalRunRequest request = new DebugFestivalRunRequest(FestivalEventKind.PINPOINT);
        stubIdempotencyPassThrough();

        given(adjustmentRepository.tryLockRequest(key)).willReturn(true);
        given(adjustmentRepository.findByRequestId(key)).willReturn(Optional.empty());
        given(daughterService.getDaughterForUpdate(MEMBER_ID, GAME_ID))
                .willReturn(new DaughterState((short) 6, (short) 10, DaughterLifecycleState.ENDED, (short) 0));

        assertThatThrownBy(() -> service.runFestival(MEMBER_ID, GAME_ID, key.toString(), request))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.GAME_ENDED);
    }

    @Test
    @DisplayName("동일 요청 키로 같은 종목을 다시 보내면 저장된 최초 응답을 복원하고 대진을 재생성하지 않는다")
    void replaysSavedResponseWhenSameKeyAndFingerprint() throws Exception {
        UUID key = UUID.randomUUID();
        DebugFestivalRunRequest request = new DebugFestivalRunRequest(FestivalEventKind.PINPOINT);
        stubIdempotencyPassThrough();

        String identity = MEMBER_ID + ":POST /v1/debug/games/" + GAME_ID + "/festival-runs:" + GAME_ID + ":"
                + mapper.writeValueAsString(request);
        String expectedFingerprint = java.util.HexFormat.of().formatHex(
                java.security.MessageDigest.getInstance("SHA-256")
                        .digest(identity.getBytes(java.nio.charset.StandardCharsets.UTF_8)));

        given(adjustmentRepository.tryLockRequest(key)).willReturn(true);
        given(adjustmentRepository.findByRequestId(key)).willReturn(Optional.of(new DebugAdjustment(
                GAME_ID,
                "FESTIVAL_RUN",
                null,
                "{\"festivalId\":100}",
                key,
                expectedFingerprint,
                "{\"eventKind\":\"PINPOINT\",\"status\":\"IN_PROGRESS\"}",
                FIXED_NOW
        )));

        IdempotencyResult<JsonNode> result = service.runFestival(MEMBER_ID, GAME_ID, key.toString(), request);

        assertThat(result.statusCode()).isEqualTo(200);
        assertThat(result.body().get("eventKind").stringValue()).isEqualTo("PINPOINT");
        assertThat(result.body().get("status").stringValue()).isEqualTo("IN_PROGRESS");
        then(daughterService).should(never()).getDaughterForUpdate(anyLong(), anyLong());
        then(festivalBracketService).should(never()).generateBracket(anyLong());
        then(adjustmentRepository).should(never()).save(any());
    }

    @Test
    @DisplayName("동일 요청 키로 다른 종목을 보내면 409 IDEMPOTENCY_KEY_REUSED를 던진다")
    void rejectsWhenSameKeyWithDifferentInput() {
        UUID key = UUID.randomUUID();
        DebugFestivalRunRequest request = new DebugFestivalRunRequest(FestivalEventKind.SPEED_BELL);

        given(adjustmentRepository.tryLockRequest(key)).willReturn(true);
        given(adjustmentRepository.findByRequestId(key)).willReturn(Optional.of(new DebugAdjustment(
                GAME_ID,
                "FESTIVAL_RUN",
                null,
                "{}",
                key,
                "different-fingerprint",
                "{\"eventKind\":\"PINPOINT\",\"status\":\"IN_PROGRESS\"}",
                FIXED_NOW
        )));

        assertThatThrownBy(() -> service.runFestival(MEMBER_ID, GAME_ID, key.toString(), request))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.IDEMPOTENCY_KEY_REUSED);
    }

    @Test
    @DisplayName("동일 키의 동시 요청 락 획득에 실패하면 409 IDEMPOTENCY_KEY_REUSED를 던진다")
    void rejectsWhenRequestLockUnavailable() {
        UUID key = UUID.randomUUID();
        DebugFestivalRunRequest request = new DebugFestivalRunRequest(FestivalEventKind.PINPOINT);

        given(adjustmentRepository.tryLockRequest(key)).willReturn(false);

        assertThatThrownBy(() -> service.runFestival(MEMBER_ID, GAME_ID, key.toString(), request))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.IDEMPOTENCY_KEY_REUSED);
    }

    @Test
    @DisplayName("문항 생성 시작 중 503 AI_SERVICE_UNAVAILABLE가 발생하면 이력을 저장하지 않고 예외를 전파한다")
    void propagates503WithoutSavingAuditWhenAiUnavailable() {
        UUID key = UUID.randomUUID();
        DebugFestivalRunRequest request = new DebugFestivalRunRequest(FestivalEventKind.WORD_PUZZLE);
        stubIdempotencyPassThrough();

        given(adjustmentRepository.tryLockRequest(key)).willReturn(true);
        given(adjustmentRepository.findByRequestId(key)).willReturn(Optional.empty());
        given(daughterService.getDaughterForUpdate(MEMBER_ID, GAME_ID))
                .willReturn(new DaughterState((short) 4, (short) 10, DaughterLifecycleState.RAISING, (short) 0));
        given(festivalRepository.findByDaughterIdAndGameYearForUpdate(GAME_ID, 4))
                .willReturn(Optional.empty());
        given(festivalRepository.saveAndFlush(any(Festival.class)))
                .willAnswer(invocation -> ((Festival) invocation.getArgument(0)).withFestivalId(200L));
        given(contentGenerationStarter.startGeneration(200L, GAME_ID, 4, FestivalEventKind.WORD_PUZZLE))
                .willThrow(new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE));

        assertThatThrownBy(() -> service.runFestival(MEMBER_ID, GAME_ID, key.toString(), request))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.AI_SERVICE_UNAVAILABLE);

        then(adjustmentRepository).should(never()).save(any());
    }

    @Test
    @DisplayName("잘못된 eventKind나 비객체 요청 본문은 400 INVALID_INPUT과 fieldErrors를 던진다")
    void validatesRequestJson() {
        assertThatThrownBy(() -> DebugFestivalRunRequest.fromJson(null))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException businessException = (BusinessException) ex;
                    assertThat(businessException.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
                    assertThat(businessException.getFieldErrors()).extracting("field").containsExactly("body");
                });

        assertThatThrownBy(() -> DebugFestivalRunRequest.fromJson(mapper.readTree("{\"eventKind\":\"UNKNOWN\"}")))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException businessException = (BusinessException) ex;
                    assertThat(businessException.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
                    assertThat(businessException.getFieldErrors()).extracting("field").containsExactly("eventKind");
                });

        assertThatThrownBy(() -> IdempotencyKey.parse("not-a-uuid", true))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_INPUT);
    }
}
