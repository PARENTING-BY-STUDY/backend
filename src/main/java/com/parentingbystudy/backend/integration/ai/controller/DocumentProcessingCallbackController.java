package com.parentingbystudy.backend.integration.ai.controller;

import com.parentingbystudy.backend.document.service.DocumentCallbackService;
import com.parentingbystudy.backend.integration.ai.dto.DocumentProcessingCallbackRequest;
import com.parentingbystudy.backend.integration.ai.dto.DocumentProcessingCallbackResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// 자료 처리 완료 콜백 수신 (AI-API-006)
@RestController
@RequiredArgsConstructor
@RequestMapping("/internal/v1/ai-callbacks")
public class DocumentProcessingCallbackController {

    private final DocumentCallbackService callbackService;

    @PostMapping("/document-processing")
    public DocumentProcessingCallbackResponse receive(
            @Valid @RequestBody DocumentProcessingCallbackRequest request) {
        callbackService.receive(request);
        return new DocumentProcessingCallbackResponse(true);
    }
}
