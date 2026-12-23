package com.parentingbystudy.backend.activity.flashcard.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

// 카드 3장에 대한 선택. 장수나 선택값이 잘못되면 400 INVALID_INPUT으로 응답한다. (ACT-API-001)
public record FlashcardSubmissionRequest(
        @NotNull(message = "카드 3장을 모두 보내 주세요.")
        @Size(min = 3, max = 3, message = "카드 3장을 모두 보내 주세요.")
        List<@NotNull(message = "카드 정보를 입력해 주세요.") @Valid Card> cards
) {

    // decision은 PASS(통과) 또는 SAVE(보관)다.
    public record Card(
            @NotBlank(message = "카드 ID를 입력해 주세요.")
            String cardId,
            @NotNull(message = "PASS 또는 SAVE를 선택해 주세요.")
            @Pattern(regexp = "PASS|SAVE", message = "PASS 또는 SAVE를 선택해 주세요.")
            String decision
    ) {
    }
}
