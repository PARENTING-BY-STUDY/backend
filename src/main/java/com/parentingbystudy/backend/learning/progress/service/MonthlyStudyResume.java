package com.parentingbystudy.backend.learning.progress.service;

// SCH-002 담당 서비스가 같은 트랜잭션에서 현재 월의 대기 상태와 준비된 후보를 확인한다.
// 유효하면 과목을 선택하고 대기를 해제한다. 후보가 아니면 예외를 던져 노트와 진도도 함께 되돌린다.
public interface MonthlyStudyResume {
    // 이번 요청이 대기를 해제하면 true, 다른 요청이 먼저 해제한 경우에만 false를 반환한다.
    boolean resume(long gameId, long progressId, long subtopicId);
}
