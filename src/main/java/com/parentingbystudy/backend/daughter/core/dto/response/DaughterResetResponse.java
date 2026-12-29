package com.parentingbystudy.backend.daughter.core.dto.response;

import java.time.OffsetDateTime;

public record DaughterResetResponse(OffsetDateTime resetAt, OffsetDateTime nextAvailableAt) {
}
