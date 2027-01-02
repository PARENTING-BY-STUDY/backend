package com.parentingbystudy.backend.document.preset.service;

import com.parentingbystudy.backend.document.dto.response.DocumentProcessingStatusResponse.Status;
import com.parentingbystudy.backend.document.entity.MemberMaterial;
import com.parentingbystudy.backend.document.entity.Source;
import com.parentingbystudy.backend.document.preset.dto.response.TopicPresetSelectionResponse;
import com.parentingbystudy.backend.document.preset.repository.TopicPresetRepository;
import com.parentingbystudy.backend.document.preset.repository.TopicPresetRepository.PresetSource;
import com.parentingbystudy.backend.document.repository.MemberMaterialRepository;
import com.parentingbystudy.backend.document.repository.SourceRepository;
import com.parentingbystudy.backend.document.service.DocumentLimitService;
import com.parentingbystudy.backend.document.service.DocumentProcessingStatusService;
import com.parentingbystudy.backend.document.service.DocumentRestoreService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import com.parentingbystudy.backend.learning.progress.service.SubjectProgressService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

import java.time.Clock;

@Service
@RequiredArgsConstructor
public class TopicPresetSelectionService {

    private final TopicPresetRepository topicPresetRepository;
    private final SourceRepository sourceRepository;
    private final MemberMaterialRepository memberMaterialRepository;
    private final DocumentLimitService documentLimitService;
    private final DocumentRestoreService documentRestoreService;
    private final DocumentProcessingStatusService documentStatusService;
    private final SubjectProgressService subjectProgressService;
    private final IdempotencyService idempotencyService;
    private final Clock clock;

    @Transactional
    public IdempotencyResult<JsonNode> selectPreset(long memberId, String presetId, String key) {
        String operation = "POST /v1/presets/" + presetId + "/selections";
        return idempotencyService.execute(memberId, key, true, operation, presetId, null, () -> {
        }, () -> new IdempotencyResult<>(HttpStatus.CREATED.value(), registerPreset(memberId, presetId)));
    }

    private TopicPresetSelectionResponse registerPreset(long memberId, String presetId) {
        PresetSource preset = topicPresetRepository.findPresetSource(parsePresetId(presetId))
                .orElseThrow(() -> new BusinessException(ErrorCode.PRESET_NOT_FOUND));
        Source source = sourceRepository.getReferenceById(preset.sourceId());

        // 업로드와 같은 회원 잠금으로 중복 등록과 보관 한도 초과를 방지한다. (DOC-API-011)
        documentLimitService.lockMember(memberId);
        MemberMaterial owned = memberMaterialRepository.findByMemberIdAndSource(memberId, source).orElse(null);
        if (owned != null && !owned.isRemoved()) {
            throw new BusinessException(ErrorCode.PRESET_ALREADY_SELECTED);
        }
        
        if (owned != null) {
            documentLimitService.requireRestorable(owned);
        } else {
            documentLimitService.requireAvailable(memberId);
        }

        // 삭제 후 다시 선택 시 기존 과목 복원, 아닐 시 과목과 진도 생성
        MemberMaterial material = owned;
        if (material != null) {
            documentRestoreService.restore(material);
        } else {
            material = memberMaterialRepository.save(
                    new MemberMaterial(memberId, source, preset.presetName(), clock.instant()));
            subjectProgressService.createProgress(material.getMaterialId());
        }
        long materialId = material.getMaterialId();
        topicPresetRepository.linkMaterial(materialId, preset.presetId());

        // 프리셋의 기존 콘텐츠가 학습 가능한 상태일 때만 등록을 확정한다. (DOC-API-011)
        Status status = documentStatusService.getProcessingStatus(memberId, materialId).status();
        if (status != Status.READY) {
            throw new IllegalStateException("학습 준비가 완료되지 않은 프리셋: " + preset.presetId());
        }
        return new TopicPresetSelectionResponse(Long.toString(materialId), Status.READY);
    }

    private int parsePresetId(String presetId) {
        try {
            return Integer.parseInt(presetId);
        } catch (NumberFormatException exception) {
            throw new BusinessException(ErrorCode.PRESET_NOT_FOUND);
        }
    }
}
