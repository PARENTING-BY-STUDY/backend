package com.parentingbystudy.backend.global.security;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Optional;

@Service
@Transactional(readOnly = true)
public class ResourceAccessService {

    private final ResourceAccessRepository repository;
    private final Clock clock;

    public ResourceAccessService(ResourceAccessRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    public void requireGame(long memberId, long gameId) {
        requireOwner(memberId, repository.gameOwner(gameId), ErrorCode.GAME_NOT_FOUND, ErrorCode.GAME_ACCESS_DENIED);
    }

    public void requireDocument(long memberId, long documentId) {
        activeDocument(memberId, documentId);
    }

    public void requireUsableDocument(long memberId, long documentId) {
        if (activeDocument(memberId, documentId).quotaLocked()) {
            throw new BusinessException(ErrorCode.SUBSCRIPTION_REQUIRED);
        }
    }

    public void requireArchivedNote(long memberId, long archivedNoteId) {
        requireOwner(memberId, repository.archivedNoteOwner(archivedNoteId),
                ErrorCode.ARCHIVED_NOTE_NOT_FOUND, ErrorCode.ARCHIVED_NOTE_ACCESS_DENIED);
    }

    public void requireSavedCard(long memberId, long cardId) {
        requireOwner(memberId, repository.savedCardOwner(cardId),
                ErrorCode.FLASHCARD_NOT_FOUND, ErrorCode.FLASHCARD_ACCESS_DENIED);
    }

    public void requireSubscription(long memberId) {
        if (!repository.subscriptionActive(memberId, clock.instant())) {
            throw new BusinessException(ErrorCode.SUBSCRIPTION_REQUIRED);
        }
    }

    private ResourceAccessRepository.DocumentOwner activeDocument(long memberId, long documentId) {
        ResourceAccessRepository.DocumentOwner owner = repository.documentOwner(documentId)
                .orElseThrow(() -> new BusinessException(ErrorCode.DOCUMENT_NOT_FOUND));
        if (owner.memberId() != memberId) {
            throw new BusinessException(ErrorCode.DOCUMENT_ACCESS_DENIED);
        }
        if (owner.removed()) {
            throw new BusinessException(ErrorCode.DOCUMENT_NOT_FOUND);
        }
        return owner;
    }

    private void requireOwner(long memberId, Optional<Long> owner, ErrorCode notFound, ErrorCode denied) {
        long ownerId = owner.orElseThrow(() -> new BusinessException(notFound));
        if (ownerId != memberId) {
            throw new BusinessException(denied);
        }
    }
}
