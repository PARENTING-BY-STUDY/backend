package com.parentingbystudy.backend.auth.entity;

public enum SessionRevocationReason {
    REPLACED,
    LOGOUT,
    PASSWORD_RESET,
    WITHDRAWAL,
    EXPIRED
}
