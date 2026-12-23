package com.parentingbystudy.backend.relationship.service;

import com.parentingbystudy.backend.activity.care.service.RestCompletionService;
import com.parentingbystudy.backend.daughter.core.entity.DaughterLifecycleState;
import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.document.dto.response.DocumentProcessingStatusResponse.Status;
import com.parentingbystudy.backend.document.service.DocumentListService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.global.idempotency.IdempotencyRepository;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService.StoredResponse;
import com.parentingbystudy.backend.integration.ai.client.ChatResponseClient;
import com.parentingbystudy.backend.integration.ai.dto.ChatResponseRequest;
import com.parentingbystudy.backend.relationship.dto.request.ChatMessageRequest;
import com.parentingbystudy.backend.relationship.dto.request.ChatMessageRequest.TopicCard;
import com.parentingbystudy.backend.relationship.dto.response.ChatMessageResponse;
import com.parentingbystudy.backend.relationship.dto.response.ChatMessageResponse.Source;
import com.parentingbystudy.backend.relationship.repository.ChatMessageRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ChatMessageService {

    private static final int MAX_REST_CHATS = 3;
    private static final int MAX_RETRIES = 3;
    private static final int PROCESSING = 102;
    private static final int FAILED = 503;
    private final ChatMessageRepository repository;
    private final IdempotencyRepository idempotencyRepository;
    private final DaughterService daughterService;
    private final RestCompletionService restCompletionService;
    private final EmotionAssessmentService emotionService;
    private final DocumentListService documentListService;
    private final ChatResponseClient client;
    private final TransactionTemplate transaction;
    private final ObjectMapper mapper;
    private final Clock clock;

    // AI 호출 전후로 트랜잭션을 분리하여 외부 응답을 기다리는 동안 DB 잠금을 유지하지 않는다.
    public ChatMessageResponse send(long memberId, long gameId, String header, ChatMessageRequest request) {
        UUID key = IdempotencyKey.parse(header, true);
        RequestKey identity = new RequestKey(memberId, key,
                "POST /v1/games/%d/chat/messages".formatted(gameId), fingerprint(request));
        PreparedChat prepared = transaction.execute(status -> prepare(gameId, identity, request));
        if (prepared.cached() != null) {
            return prepared.cached();
        }

        try {
            ChatMessageResponse answer = generate(prepared);
            return transaction.execute(status -> complete(gameId, identity, prepared, answer));
        } catch (RuntimeException exception) {
            transaction.executeWithoutResult(status -> {
                repository.lockRequest(identity.memberId(), identity.key());
                repository.fail(prepared.chatId());
                save(identity, FAILED, prepared.chatId());
            });
            throw exception;
        }
    }

    private PreparedChat prepare(long gameId, RequestKey key, ChatMessageRequest request) {
        lock(key);
        var stored = idempotencyRepository.find(key.memberId(), key.key())
                .map(json -> mapper.readValue(json, StoredResponse.class)).orElse(null);
        Long previousChatId = null;
        if (stored != null) {
            if (!stored.operation().equals(key.operation()) || !stored.fingerprint().equals(key.fingerprint())) {
                throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
            }
            if (stored.statusCode() == 200) {
                return new PreparedChat(0, 0, null, Map.of(),
                        mapper.treeToValue(stored.body(), ChatMessageResponse.class));
            }
            if (stored.statusCode() == PROCESSING) {
                throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
            }
            previousChatId = stored.body().longValue();
        }

        var daughter = daughterService.getDaughterForUpdate(key.memberId(), gameId);
        validateLifecycle(daughter.lifecycleState());
        Long slotId = request.slotId();
        if (previousChatId != null) {
            slotId = repository.findSlot(previousChatId).orElse(null);
        } else if (slotId == null) {
            slotId = repository.findCurrentRest(gameId, daughter.year(), daughter.month()).orElse(null);
        }
        if (slotId != null) {
            restCompletionService.validateRestSlot(key.memberId(), gameId, slotId);
            // 완료된 대화와 진행 중인 요청의 자리를 함께 확인하여 동시 성공 3회를 보장한다.
            if (repository.countSuccessfulRestChats(slotId) >= MAX_REST_CHATS) {
                throw new BusinessException(ErrorCode.CHAT_LIMIT_REACHED);
            }
            if (repository.countRestReservations(slotId) >= MAX_REST_CHATS) {
                throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
            }
        }

        var emotion = emotionService.getOrInitializeCurrentAssessment(gameId);
        Map<String, String> materials = new LinkedHashMap<>();
        boolean study = request.topicCard() == TopicCard.STUDY;
        if (study) {
            documentListService.getDocuments(key.memberId()).documents().stream()
                    .filter(document -> !document.locked() && document.status() == Status.READY)
                    .forEach(document -> repository.findSourceId(key.memberId(), Long.parseLong(document.documentId()))
                            .ifPresent(source -> materials.putIfAbsent(source.toString(), document.documentId())));
        }
        var records = study ? List.<ChatResponseRequest.RecentRecord>of()
                : repository.findRecentRecords(gameId);
        var aiRequest = new ChatResponseRequest(request.message(), request.topicCard().name(),
                List.copyOf(materials.keySet()), emotion.emotion().name(), daughter.year(), daughter.month(), records);

        long chatId;
        if (previousChatId != null) {
            chatId = previousChatId;
            repository.restart(chatId, emotion.assessmentId(), clock.instant());
        } else {
            chatId = repository.create(gameId, emotion.assessmentId(), request.topicCard().databaseCode(),
                    request.message(), clock.instant());
            if (slotId != null) {
                repository.linkRest(chatId, slotId);
            }
        }
        save(key, PROCESSING, chatId);
        return new PreparedChat(chatId, emotion.assessmentId(), aiRequest, materials, null);
    }

    private ChatMessageResponse generate(PreparedChat prepared) {
        for (int attempt = 0; ; attempt++) {
            try {
                return client.generate(prepared.aiRequest());
            } catch (BusinessException exception) {
                if (exception.getErrorCode() != ErrorCode.AI_SERVICE_UNAVAILABLE || attempt == MAX_RETRIES) {
                    throw exception;
                }
                int retryCount = attempt + 1;
                transaction.executeWithoutResult(status -> repository.retry(prepared.chatId(), retryCount));
            }
        }
    }

    private ChatMessageResponse complete(long gameId, RequestKey key, PreparedChat prepared, ChatMessageResponse answer) {
        repository.lockRequest(key.memberId(), key.key());
        var daughter = daughterService.getDaughterForUpdate(key.memberId(), gameId);
        validateLifecycle(daughter.lifecycleState());
        repository.findSlot(prepared.chatId()).ifPresent(slot -> restCompletionService.validateRestSlot(key.memberId(), gameId, slot));
        if (answer == null || answer.answer() == null || answer.answer().isBlank() || answer.sources() == null) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }
        List<Source> sources = new ArrayList<>();
        HashSet<Long> savedLocators = new HashSet<>();
        for (Source source : answer.sources()) {
            if (source == null || source.locator() == null || source.locator().isBlank()) {
                throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
            }
            String material = prepared.materials().get(source.documentId());
            if (material == null) {
                throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
            }
            long commonId = parseId(source.documentId());
            if (!repository.findSourceId(key.memberId(), parseId(material)).filter(id -> id == commonId).isPresent()) {
                throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
            }
            long chunkId = parseId(source.chunkId());
            long locatorId = parseId(source.locatorId());
            String excerpt = repository.findEvidence(commonId, chunkId, locatorId)
                    .orElseThrow(() -> new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR));
            if (savedLocators.add(locatorId)) {
                repository.saveEvidence(prepared.chatId(), locatorId, excerpt);
                sources.add(new Source(material, source.chunkId(), source.locatorId(), source.locator()));
            }
        }
        ChatMessageResponse result = new ChatMessageResponse(answer.answer(), sources);
        repository.findSlot(prepared.chatId()).ifPresent(slot -> repository.startRest(slot, prepared.emotionId(), daughter.stress()));
        repository.succeed(prepared.chatId(), result.answer());
        save(key, 200, result);
        return result;
    }

    private void validateLifecycle(DaughterLifecycleState state) {
        if (state == DaughterLifecycleState.RUNAWAY) {
            throw new BusinessException(ErrorCode.DAUGHTER_RUNAWAY);
        }
        if (state == DaughterLifecycleState.ENDED) {
            throw new BusinessException(ErrorCode.GAME_ENDED);
        }
    }

    private void lock(RequestKey key) {
        if (!idempotencyRepository.tryLock(key.memberId(), key.key())) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
        }
    }

    private void save(RequestKey key, int status, Object body) {
        var record = new StoredResponse(key.operation(), key.fingerprint(), status, mapper.valueToTree(body), clock.instant());
        idempotencyRepository.save(key.memberId(), key.key(), mapper.writeValueAsString(record));
    }

    private String fingerprint(ChatMessageRequest request) {
        try {
            byte[] bytes = mapper.writeValueAsString(request).getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private long parseId(String value) {
        try {
            long id = Long.parseLong(value);
            if (id <= 0) {
                throw new NumberFormatException();
            }
            return id;
        } catch (NumberFormatException exception) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }
    }

    private record RequestKey(long memberId, UUID key, String operation, String fingerprint) {
    }

    private record PreparedChat(long chatId, long emotionId, ChatResponseRequest aiRequest, Map<String, String> materials,
                                ChatMessageResponse cached) {
    }
}
