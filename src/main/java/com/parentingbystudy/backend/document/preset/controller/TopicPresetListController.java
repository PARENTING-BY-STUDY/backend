package com.parentingbystudy.backend.document.preset.controller;

import com.parentingbystudy.backend.document.preset.dto.response.TopicPresetListResponse;
import com.parentingbystudy.backend.document.preset.service.TopicPresetListService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class TopicPresetListController {

    private final TopicPresetListService topicPresetListService;

    @GetMapping("/v1/presets")
    public TopicPresetListResponse getPresets() {
        return topicPresetListService.getPresets();
    }
}
