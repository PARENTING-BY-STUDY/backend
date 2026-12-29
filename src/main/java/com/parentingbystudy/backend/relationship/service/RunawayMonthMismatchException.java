package com.parentingbystudy.backend.relationship.service;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.relationship.dto.response.RunawayMonthAdvanceResponse.GameMonth;
import lombok.Getter;

@Getter
public class RunawayMonthMismatchException extends BusinessException {

    private final GameMonth current;

    public RunawayMonthMismatchException(int year, int month) {
        super(ErrorCode.GAME_MONTH_MISMATCH);
        this.current = new GameMonth(year, month);
    }
}
