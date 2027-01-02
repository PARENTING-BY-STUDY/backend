package com.parentingbystudy.backend.global.error;

import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public enum ErrorCode {

    // 공통
    INVALID_INPUT(HttpStatus.BAD_REQUEST, "INVALID_INPUT", "입력값을 확인해 주세요."),
    IDEMPOTENCY_KEY_REUSED(HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_REUSED", "같은 요청 키로 다른 내용을 보냈습니다."),
    ACCESS_DENIED(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "접근 권한이 없습니다."),
    INTERNAL_SERVER_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_SERVER_ERROR", "서버 내부 오류가 발생했습니다."),

    // 인증·회원
    AUTHENTICATION_REQUIRED(HttpStatus.UNAUTHORIZED, "AUTHENTICATION_REQUIRED", "로그인이 필요합니다."),
    AUTH_TOKEN_INVALID(HttpStatus.UNAUTHORIZED, "AUTH_TOKEN_INVALID", "유효하지 않은 인증 정보입니다."),
    AUTH_TOKEN_EXPIRED(HttpStatus.UNAUTHORIZED, "AUTH_TOKEN_EXPIRED", "로그인 정보가 만료되었습니다."),
    SESSION_REPLACED(HttpStatus.UNAUTHORIZED, "SESSION_REPLACED", "다른 기기에서 로그인되어 로그아웃되었습니다."),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "아이디 또는 비밀번호가 일치하지 않습니다"),
    LOGIN_TEMPORARILY_LOCKED(HttpStatus.TOO_MANY_REQUESTS, "LOGIN_TEMPORARILY_LOCKED", "30초 후 다시 시도해 주세요."),
    SIGNUP_INPUT_INVALID(HttpStatus.BAD_REQUEST, "SIGNUP_INPUT_INVALID", "회원가입 입력값을 확인해 주세요."),
    EMAIL_ALREADY_EXISTS(HttpStatus.CONFLICT, "EMAIL_ALREADY_EXISTS", "이미 가입된 이메일입니다."),
    NICKNAME_ALREADY_EXISTS(HttpStatus.CONFLICT, "NICKNAME_ALREADY_EXISTS", "이미 사용 중인 닉네임입니다."),
    SIGNUP_METHOD_MISMATCH(HttpStatus.CONFLICT, "SIGNUP_METHOD_MISMATCH", "다른 방식으로 가입된 이메일입니다. 처음 가입한 방식으로 로그인해 주세요."), // 고도화: MVP는 가입 방식 간 이메일 중복을 확인하지 않음(기획서 4-1)
    SOCIAL_AUTH_FAILED(HttpStatus.UNAUTHORIZED, "SOCIAL_AUTH_FAILED", "간편 로그인에 실패했습니다."),
    PASSWORD_RULE_VIOLATION(HttpStatus.BAD_REQUEST, "PASSWORD_RULE_VIOLATION", "비밀번호 규칙을 확인해 주세요."),
    RESET_LINK_EXPIRED(HttpStatus.GONE, "RESET_LINK_EXPIRED", "만료되었거나 이미 사용한 링크입니다."),
    RESET_REQUEST_TOO_FREQUENT(HttpStatus.TOO_MANY_REQUESTS, "RESET_REQUEST_TOO_FREQUENT", "1분 후 다시 요청해 주세요."),
    NICKNAME_INVALID(HttpStatus.BAD_REQUEST, "NICKNAME_INVALID", "닉네임은 2~16자로 입력해 주세요. (공백만 입력 불가)"),
    NICKNAME_TICKET_REQUIRED(HttpStatus.CONFLICT, "NICKNAME_TICKET_REQUIRED", "닉네임 변경권이 없습니다."),
    WITHDRAWAL_PENDING(HttpStatus.CONFLICT, "WITHDRAWAL_PENDING", "탈퇴 처리 중인 계정입니다."),
    WITHDRAWAL_NOT_PENDING(HttpStatus.CONFLICT, "WITHDRAWAL_NOT_PENDING", "탈퇴 대기 중인 계정이 아닙니다."),
    SUBSCRIPTION_REQUIRED(HttpStatus.FORBIDDEN, "SUBSCRIPTION_REQUIRED", "구독 회원만 이용할 수 있습니다."),
    DEVELOPER_ONLY(HttpStatus.FORBIDDEN, "DEVELOPER_ONLY", "개발자 권한이 필요합니다."),
    SERVICE_AUTH_FAILED(HttpStatus.UNAUTHORIZED, "SERVICE_AUTH_FAILED", "서비스 인증에 실패했습니다."),

    // 육성
    GAME_NOT_FOUND(HttpStatus.NOT_FOUND, "GAME_NOT_FOUND", "딸 정보를 찾을 수 없습니다."),
    GAME_ACCESS_DENIED(HttpStatus.FORBIDDEN, "GAME_ACCESS_DENIED", "다른 회원의 딸에 접근할 수 없습니다."),
    GAME_ALREADY_EXISTS(HttpStatus.CONFLICT, "GAME_ALREADY_EXISTS", "이미 육성 중인 딸이 있습니다."),
    NEW_DAUGHTER_SUBSCRIPTION_REQUIRED(HttpStatus.FORBIDDEN, "NEW_DAUGHTER_SUBSCRIPTION_REQUIRED", "엔딩을 본 무료 회원은 구독 후 새 딸을 키울 수 있습니다."),
    DAUGHTER_RUNAWAY(HttpStatus.CONFLICT, "DAUGHTER_RUNAWAY", "가출 중에는 할 수 없습니다."),
    RESET_ALREADY_USED(HttpStatus.CONFLICT, "RESET_ALREADY_USED", "이번 주 초기화 기회를 이미 사용했습니다."),
    ENDING_NOT_DECIDED(HttpStatus.CONFLICT, "ENDING_NOT_DECIDED", "아직 엔딩이 정해지지 않았습니다."),
    GAME_ENDED(HttpStatus.CONFLICT, "GAME_ENDED", "육성이 끝난 회차입니다."),
    NOT_RUNAWAY(HttpStatus.CONFLICT, "NOT_RUNAWAY", "현재 진행 중인 가출이 없습니다."),
    RUNAWAY_NOT_ENDED(HttpStatus.CONFLICT, "RUNAWAY_NOT_ENDED", "아직 복귀할 때가 아닙니다."),
    RUNAWAY_RETURN_REQUIRED(HttpStatus.CONFLICT, "RUNAWAY_RETURN_REQUIRED", "가출 기간이 끝났습니다. 먼저 딸을 맞이해 주세요."),
    GAME_MONTH_MISMATCH(HttpStatus.CONFLICT, "GAME_MONTH_MISMATCH", "이미 다음 달로 넘어갔습니다. 화면을 새로 고쳐 주세요."),

    // 학습 자료
    DOCUMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "DOCUMENT_NOT_FOUND", "자료를 찾을 수 없습니다."),
    DOCUMENT_ACCESS_DENIED(HttpStatus.FORBIDDEN, "DOCUMENT_ACCESS_DENIED", "다른 회원의 자료에 접근할 수 없습니다."),
    DOCUMENT_LIMIT_EXCEEDED(HttpStatus.FORBIDDEN, "DOCUMENT_LIMIT_EXCEEDED", "자료 보관 한도를 넘었습니다."),
    DOCUMENT_ALREADY_UPLOADED(HttpStatus.CONFLICT, "DOCUMENT_ALREADY_UPLOADED", "이미 업로드된 파일입니다."),
    FILE_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE, "FILE_TOO_LARGE", "파일 용량 한도를 넘었습니다."),
    PDF_PAGE_LIMIT_EXCEEDED(HttpStatus.CONTENT_TOO_LARGE, "PDF_PAGE_LIMIT_EXCEEDED", "쪽수 한도를 넘었습니다."),
    FILE_TYPE_UNSUPPORTED(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "FILE_TYPE_UNSUPPORTED", "지원하지 않는 파일 형식입니다."),
    FILE_PASSWORD_PROTECTED(HttpStatus.UNPROCESSABLE_CONTENT, "FILE_PASSWORD_PROTECTED", "암호가 설정되어 있어 파일을 읽을 수 없습니다."),
    FILE_INVALID(HttpStatus.UNPROCESSABLE_CONTENT, "FILE_INVALID", "파일이 손상되어 읽을 수 없습니다."),
    FILE_TEXT_UNREADABLE(HttpStatus.UNPROCESSABLE_CONTENT, "FILE_TEXT_UNREADABLE", "파일에서 텍스트를 읽을 수 없습니다."),
    DOCUMENT_PROCESSING(HttpStatus.CONFLICT, "DOCUMENT_PROCESSING", "자료를 처리하는 중입니다."),
    DOCUMENT_NOT_FAILED(HttpStatus.CONFLICT, "DOCUMENT_NOT_FAILED", "다시 시도할 수 있는 상태가 아닙니다."),
    SUBTOPIC_NOT_FOUND(HttpStatus.NOT_FOUND, "SUBTOPIC_NOT_FOUND", "소주제를 찾을 수 없습니다."),
    FLASHCARD_NOT_FOUND(HttpStatus.NOT_FOUND, "FLASHCARD_NOT_FOUND", "보관 카드를 찾을 수 없습니다."),
    FLASHCARD_ACCESS_DENIED(HttpStatus.FORBIDDEN, "FLASHCARD_ACCESS_DENIED", "다른 회원의 보관 카드에 접근할 수 없습니다."),
    ARCHIVED_NOTE_NOT_FOUND(HttpStatus.NOT_FOUND, "ARCHIVED_NOTE_NOT_FOUND", "보관된 노트를 찾을 수 없습니다."),
    ARCHIVED_NOTE_ACCESS_DENIED(HttpStatus.FORBIDDEN, "ARCHIVED_NOTE_ACCESS_DENIED", "다른 회원의 보관 노트에 접근할 수 없습니다."),
    PRESET_NOT_FOUND(HttpStatus.NOT_FOUND, "PRESET_NOT_FOUND", "프리셋을 찾을 수 없습니다."),
    PRESET_ALREADY_SELECTED(HttpStatus.CONFLICT, "PRESET_ALREADY_SELECTED", "이미 추가한 프리셋입니다."),

    // 일정·활동
    SCHEDULE_INPUT_INVALID(HttpStatus.BAD_REQUEST, "SCHEDULE_INPUT_INVALID", "일정 편성을 확인해 주세요."),
    SCHEDULE_NOT_ALLOWED(HttpStatus.CONFLICT, "SCHEDULE_NOT_ALLOWED", "지금은 일정을 편성할 수 없습니다."),
    SLOT_NOT_FOUND(HttpStatus.NOT_FOUND, "SLOT_NOT_FOUND", "행동칸을 찾을 수 없습니다."),
    SLOT_STATE_INVALID(HttpStatus.CONFLICT, "SLOT_STATE_INVALID", "지금 진행할 수 없는 행동칸입니다."),
    QUIZ_ATTEMPT_NOT_FOUND(HttpStatus.NOT_FOUND, "QUIZ_ATTEMPT_NOT_FOUND", "퀴즈 진행 정보를 찾을 수 없습니다."),
    QUIZ_ALREADY_ANSWERED(HttpStatus.CONFLICT, "QUIZ_ALREADY_ANSWERED", "이미 답했거나 끝난 퀴즈입니다."),
    ANSWER_INVALID(HttpStatus.BAD_REQUEST, "ANSWER_INVALID", "답안 형식을 확인해 주세요."),
    ANSWER_ALREADY_SUBMITTED(HttpStatus.CONFLICT, "ANSWER_ALREADY_SUBMITTED", "이미 답한 문항입니다."),
    HINT_NOT_AVAILABLE(HttpStatus.CONFLICT, "HINT_NOT_AVAILABLE", "사용할 수 있는 힌트가 없습니다."),
    SUBTOPIC_ADVANCE_NOT_READY(HttpStatus.CONFLICT, "SUBTOPIC_ADVANCE_NOT_READY", "아직 다음 소주제로 넘어갈 수 없습니다."),
    CHAT_MESSAGE_INVALID(HttpStatus.BAD_REQUEST, "CHAT_MESSAGE_INVALID", "질문 내용을 확인해 주세요."),
    CHAT_LIMIT_REACHED(HttpStatus.CONFLICT, "CHAT_LIMIT_REACHED", "이번 휴식에서는 더 대화할 수 없습니다."),

    // 수확제
    FESTIVAL_NOT_OPEN(HttpStatus.CONFLICT, "FESTIVAL_NOT_OPEN", "지금은 수확제 기간이 아닙니다."),
    FESTIVAL_EVENT_ALREADY_SELECTED(HttpStatus.CONFLICT, "FESTIVAL_EVENT_ALREADY_SELECTED", "이미 종목을 선택했습니다."),
    FESTIVAL_EVENT_NOT_SELECTED(HttpStatus.CONFLICT, "FESTIVAL_EVENT_NOT_SELECTED", "선택한 종목이 아닙니다."),
    FESTIVAL_BRACKET_NOT_READY(HttpStatus.CONFLICT, "FESTIVAL_BRACKET_NOT_READY", "아직 종목을 선택하지 않았습니다."),
    FESTIVAL_CONTENT_NOT_READY(HttpStatus.CONFLICT, "FESTIVAL_CONTENT_NOT_READY", "문제를 준비하고 있습니다."),
    FESTIVAL_CONTENT_NOT_FAILED(HttpStatus.CONFLICT, "FESTIVAL_CONTENT_NOT_FAILED", "다시 만들 문제가 없습니다."),
    FESTIVAL_ALREADY_STARTED(HttpStatus.CONFLICT, "FESTIVAL_ALREADY_STARTED", "이미 시작한 수확제는 건너뛸 수 없습니다. 경기를 기권해 주세요."),
    FESTIVAL_ALREADY_FINISHED(HttpStatus.CONFLICT, "FESTIVAL_ALREADY_FINISHED", "이미 끝난 수확제입니다."),
    QUESTION_ALREADY_ANSWERED(HttpStatus.CONFLICT, "QUESTION_ALREADY_ANSWERED", "이미 답한 문제입니다."),
    MATCH_NOT_FOUND(HttpStatus.NOT_FOUND, "MATCH_NOT_FOUND", "경기를 찾을 수 없습니다."),
    MATCH_NOT_PLAYABLE(HttpStatus.CONFLICT, "MATCH_NOT_PLAYABLE", "지금 진행할 수 있는 경기가 아닙니다."),
    MATCH_ALREADY_FINISHED(HttpStatus.CONFLICT, "MATCH_ALREADY_FINISHED", "이미 끝난 경기입니다."),

    // 상점·구독·랭킹
    SHOP_TYPE_INVALID(HttpStatus.BAD_REQUEST, "SHOP_TYPE_INVALID", "상점 종류를 확인해 주세요."),
    PRODUCT_NOT_FOUND(HttpStatus.NOT_FOUND, "PRODUCT_NOT_FOUND", "상품을 찾을 수 없습니다."),
    INSUFFICIENT_GOLD(HttpStatus.CONFLICT, "INSUFFICIENT_GOLD", "골드가 부족합니다."),
    FREE_HINT_REMAINING(HttpStatus.CONFLICT, "FREE_HINT_REMAINING", "무료 힌트가 남아 있습니다."),
    BUNDLE_ODDS_CHANGED(HttpStatus.CONFLICT, "BUNDLE_ODDS_CHANGED", "보따리 확률이 바뀌었습니다. 다시 확인해 주세요."),
    ITEM_NOT_FOUND(HttpStatus.NOT_FOUND, "ITEM_NOT_FOUND", "아이템을 찾을 수 없습니다."),
    ITEM_NOT_OWNED(HttpStatus.CONFLICT, "ITEM_NOT_OWNED", "보유하지 않은 아이템입니다."),
    ROOM_SLOT_INVALID(HttpStatus.BAD_REQUEST, "ROOM_SLOT_INVALID", "가구 자리를 확인해 주세요."),
    FURNITURE_SLOT_MISMATCH(HttpStatus.CONFLICT, "FURNITURE_SLOT_MISMATCH", "이 자리에 놓을 수 없는 가구입니다."),
    SUBSCRIPTION_NOT_EXPIRED(HttpStatus.CONFLICT, "SUBSCRIPTION_NOT_EXPIRED", "유지 과목을 고를 상태가 아닙니다."),
    SUBSCRIPTION_ALREADY_ACTIVE(HttpStatus.CONFLICT, "SUBSCRIPTION_ALREADY_ACTIVE", "이미 구독 중입니다."),
    RANKING_GROUP_NOT_ASSIGNED(HttpStatus.NOT_FOUND, "RANKING_GROUP_NOT_ASSIGNED", "아직 랭킹 그룹이 편성되지 않았습니다."),

    // AI 연동
    AI_INPUT_UNPROCESSABLE(HttpStatus.UNPROCESSABLE_CONTENT, "AI_INPUT_UNPROCESSABLE", "AI가 처리할 수 없는 입력입니다."),
    AI_SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "AI_SERVICE_UNAVAILABLE", "AI 응답을 받지 못했습니다. 잠시 후 다시 시도해 주세요."),

    // 디버그
    API_NOT_FOUND(HttpStatus.NOT_FOUND, "API_NOT_FOUND", "요청한 API를 찾을 수 없습니다."),
    DEBUG_VALUE_OUT_OF_RANGE(HttpStatus.BAD_REQUEST, "DEBUG_VALUE_OUT_OF_RANGE", "수치 범위를 확인해 주세요.");

    private final HttpStatus status;
    private final String code;
    private final String message;

    ErrorCode(HttpStatus status, String code, String message) {
        this.status = status;
        this.code = code;
        this.message = message;
    }
}
