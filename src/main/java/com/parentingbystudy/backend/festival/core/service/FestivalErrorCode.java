package com.parentingbystudy.backend.festival.core.service;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

// global/error(AUTH-API-008) 머지 전까지 수확제 도메인 내부에서 사용하는 오류 코드 정의
@Getter
@RequiredArgsConstructor
public enum FestivalErrorCode {

    INVALID_INPUT(HttpStatus.BAD_REQUEST, "INVALID_INPUT", "입력값을 확인해 주세요."),
    AUTHENTICATION_REQUIRED(HttpStatus.UNAUTHORIZED, "AUTHENTICATION_REQUIRED", "로그인이 필요합니다."),
    GAME_ACCESS_DENIED(HttpStatus.FORBIDDEN, "GAME_ACCESS_DENIED", "다른 회원의 딸에 접근할 수 없습니다."),
    GAME_NOT_FOUND(HttpStatus.NOT_FOUND, "GAME_NOT_FOUND", "딸 정보를 찾을 수 없습니다."),
    FESTIVAL_NOT_OPEN(HttpStatus.CONFLICT, "FESTIVAL_NOT_OPEN", "지금은 수확제 기간이 아닙니다."),
    INTERNAL_SERVER_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_SERVER_ERROR", "서버 내부 오류가 발생했습니다.");

    private final HttpStatus status;
    private final String code;
    private final String message;
}
