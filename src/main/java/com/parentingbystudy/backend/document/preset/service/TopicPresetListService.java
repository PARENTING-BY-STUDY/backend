package com.parentingbystudy.backend.document.preset.service;

import com.parentingbystudy.backend.document.preset.dto.response.TopicPresetListResponse;
import com.parentingbystudy.backend.document.preset.repository.TopicPresetRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class TopicPresetListService {

    private final TopicPresetRepository topicPresetRepository;

    @Transactional(readOnly = true)
    public TopicPresetListResponse getPresets() {
        List<TopicPresetListResponse.Preset> presets = topicPresetRepository.findAllPresets().stream()
                .map(preset -> new TopicPresetListResponse.Preset(
                        Integer.toString(preset.presetId()), preset.presetName()))
                .toList();
        return new TopicPresetListResponse(presets);
    }
}
