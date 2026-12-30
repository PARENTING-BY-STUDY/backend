package com.parentingbystudy.backend.document.preset.dto.response;

import java.util.List;

public record TopicPresetListResponse(List<Preset> presets) {

    public record Preset(String presetId, String title) {
    }
}
