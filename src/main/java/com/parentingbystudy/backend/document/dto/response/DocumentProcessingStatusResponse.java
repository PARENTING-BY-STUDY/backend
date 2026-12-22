package com.parentingbystudy.backend.document.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.parentingbystudy.backend.document.entity.SourceProcessingStage;

import java.util.List;

// 값이 null인 필드도 JSON 응답에 포함한다. (DOC-API-017)
@JsonInclude(JsonInclude.Include.ALWAYS)
public record DocumentProcessingStatusResponse(
        // 업로드 응답에서 받은 회원 과목 ID
        String documentId,
        // 서비스가 판단한 자료 전체의 처리 상태
        Status status,
        // 학습 가능한 소주제 목록을 담는 객체. (READY일 때만 반환)
        Curriculum curriculum,
        // FAILED일 때 자료 처리가 멈춘 단계 코드
        SourceProcessingStage failedStep,
        // FAILED일 때 저장된 실패 코드. 저장된 코드가 없으면 null이다.
        String failureCode
) {
    public DocumentProcessingStatusResponse {
        // 커리큘럼은 READY 응답에, 실패 정보는 FAILED 응답에만 담는다. (DOC-API-017)
        if (status != Status.READY) {
            curriculum = null;
        }
        if (status != Status.FAILED) {
            failedStep = null;
            failureCode = null;
        }
    }

    public enum Status {
        // 자료가 접수되어 처리를 기다리는 상태
        QUEUED,
        // 자료를 분석하거나 학습 콘텐츠를 준비하는 상태
        PROCESSING,
        // 소주제별 검증된 노트와 학습 활동이 준비되어 학습할 수 있는 상태
        READY,
        // 자료 처리가 실패로 종료된 상태
        FAILED
    }

    public record Curriculum(
            // 서비스가 학습 순서대로 전달한 소주제 목록
            List<Subtopic> subtopics
    ) {

        public Curriculum {
            // 원본 목록이 나중에 변경되어도 응답 목록은 생성 시점의 내용과 순서를 유지한다.
            subtopics = List.copyOf(subtopics);
        }
    }

    public record Subtopic(
            // 학습 진입 등에 사용하는 소주제 ID
            String subtopicId,
            // 화면에 표시할 소주제 제목
            String title,
            // 커리큘럼에서의 학습 순서. (첫 소주제는 1)
            int position
    ) {
    }

}
