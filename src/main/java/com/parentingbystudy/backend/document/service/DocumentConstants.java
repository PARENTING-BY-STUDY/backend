package com.parentingbystudy.backend.document.service;

// 회원 유형별 보유 과목 수 한도 (DOC-API-012, DOC-API-001)
public final class DocumentConstants {

    // 무료 회원 활성 과목 수
    public static final int FREE_MATERIAL_LIMIT = 1;
    // 유료 회원 활성 과목 수
    public static final int PAID_MATERIAL_LIMIT = 10;

    private DocumentConstants() {
    }
}