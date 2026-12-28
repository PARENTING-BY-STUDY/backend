package com.parentingbystudy.backend.learning.content.service;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import com.parentingbystudy.backend.learning.content.repository.ArchivedNoteDeletionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ArchivedNoteDeletionService {

    private final ArchivedNoteDeletionRepository repository;
    private final ResourceAccessService resourceAccessService;
    private final IdempotencyService idempotencyService;

    // 이 회원의 보관 연결만 해제한다. 게임의 과목, 다른 회원의 보관 노트, 공통 노트는 그대로 둔다. (DOC-API-009)
    // TODO: 보관한 모든 회원이 삭제한 뒤 공통 노트를 정리하는 일은, 원본·그래프 정리 방식을 정한 다음 연결한다.
    // 요청 키는 선택 사항이다. 키를 보낸 재시도는 이미 지운 노트여도 처음 성공 결과(204)를 돌려준다.
    // 삭제는 됐는데 응답만 받지 못한 회원이 다시 눌렀을 때 "없는 노트" 오류를 보지 않게 하기 위해서다.
    @Transactional
    public void deleteArchivedNote(long memberId, long archivedNoteId, String key) {
        // execute는 같은 키의 요청이 이미 성공했는지 먼저 확인하고, 처음일 때만 아래 두 단계를 실행한다.
        // 키를 보내지 않으면 매번 두 단계를 그대로 실행한다.
        idempotencyService.execute(memberId, key, false,
                "DELETE /v1/archived-notes/%d".formatted(archivedNoteId), archivedNoteId, null,
                // 1. 본인의 보관 노트인지 확인한다. 없거나 이미 삭제했으면 404, 다른 회원의 노트면 403이다.
                () -> resourceAccessService.requireArchivedNote(memberId, archivedNoteId),
                () -> {
                    // 2. 확인한 직후 다른 요청이 먼저 지웠을 수 있다. 지운 것이 없으면 성공이 아니라 없는 노트로 알린다.
                    if (!repository.delete(memberId, archivedNoteId)) {
                        throw new BusinessException(ErrorCode.ARCHIVED_NOTE_NOT_FOUND);
                    }
                    return new IdempotencyResult<>(HttpStatus.NO_CONTENT.value(), null);
                });
    }
}
