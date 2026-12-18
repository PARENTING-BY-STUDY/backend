package com.parentingbystudy.backend.festival.core.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.parentingbystudy.backend.festival.core.service.FestivalApiException.FieldErrorDetail;
import java.util.List;

public record FestivalErrorResponse(
        int statusCode,
        String businessCode,
        String message,
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        List<FieldErrorDetail> fieldErrors
) {
}
