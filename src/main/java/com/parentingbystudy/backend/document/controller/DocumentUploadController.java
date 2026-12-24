package com.parentingbystudy.backend.document.controller;

import com.parentingbystudy.backend.document.service.DocumentUploadService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.JsonNode;

import java.util.List;

// 학습 자료 업로드 (DOC-API-012)
@RestController
@RequiredArgsConstructor
public class DocumentUploadController {

    private final DocumentUploadService service;

    @PostMapping(value = "/v1/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<JsonNode> upload(@AuthenticationPrincipal MemberPrincipal member,
                                           @RequestHeader(IdempotencyKey.HEADER) String key,
                                           @RequestParam("file") List<MultipartFile> files) {
        // 파일은 한 번에 1개만 받는다. 여러 개 전송 시 거절한다.
        if (files.size() != 1) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }

        // 재전송 시에도 처음과 같은 응답이 나가도록 결과를 그대로 전달한다.
        IdempotencyResult<JsonNode> result = service.upload(member.memberId(), key, files.getFirst());
        HttpHeaders headers = new HttpHeaders();
        result.headers().forEach((name, values) -> headers.put(name, values));
        return ResponseEntity.status(result.statusCode()).headers(headers).body(result.body());
    }
}
