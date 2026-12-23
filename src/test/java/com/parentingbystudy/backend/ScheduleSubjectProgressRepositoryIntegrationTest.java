package com.parentingbystudy.backend;

import com.parentingbystudy.backend.schedule.repository.ScheduleSubjectProgressRepository;
import com.parentingbystudy.backend.schedule.repository.ScheduleSubjectProgressRepository.CurrentSubject;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

@SpringBootTest(properties =
        "app.jwt.secret=schedule-progress-integration-test-key-123")
@Import(TestcontainersConfiguration.class)
@Sql("/sch001-schedule-data.sql")
class ScheduleSubjectProgressRepositoryIntegrationTest {

    private static final long MEMBER_ID = 9601L;

    @Autowired
    private ScheduleSubjectProgressRepository repository;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void findsCurrentAndNextSubtopics() {

        // 정상 과목에 두 번째와 세 번째 소주제를 추가한다.
        jdbc.update("""
                INSERT INTO tbl_subtopic (
                    subtopic_id, source_id,
                    subtopic_title, sort_no
                )
                VALUES
                    (9822, 9801, '두 번째 소주제', 2),
                    (9823, 9801, '세 번째 소주제', 3)
                """);

        List<CurrentSubject> subjects =
                findCurrentSubjects(MEMBER_ID);

        // 현재 소주제 바로 다음 순서의 소주제를 조회한다.
        // 마지막 소주제의 다음 ID는 null이다. (SCH-API-002)
        assertThat(subjects)
                .extracting(
                        CurrentSubject::getDocumentId,
                        CurrentSubject::getProgressId,
                        CurrentSubject::getCurrentSubtopicId,
                        CurrentSubject::getNextSubtopicId)
                .containsExactly(
                        tuple(9901L, 9911L, 9821L, 9822L),
                        tuple(9906L, 9916L, 9825L, null));
    }

    @Test
    void excludesRemovedLockedAndCompletedSubjects() {

        // 삭제 및 잠금 과목에도 현재 소주제를 구성한다.
        jdbc.update("""
                INSERT INTO tbl_subtopic (
                    subtopic_id, source_id,
                    subtopic_title, sort_no
                )
                VALUES
                    (9823, 9803, '삭제 과목 소주제', 1),
                    (9824, 9804, '잠금 과목 소주제', 1)
                """);

        jdbc.update("""
                UPDATE tbl_subject_progress
                SET current_subtopic_id = 9823
                WHERE progress_id = 9913
                """);

        jdbc.update("""
                UPDATE tbl_subject_progress
                SET current_subtopic_id = 9824
                WHERE progress_id = 9914
                """);

        // 다른 정상 과목을 학습 완료 상태로 변경한다.
        jdbc.update("""
                UPDATE tbl_subject_progress
                SET completed_at = CURRENT_TIMESTAMP
                WHERE progress_id = 9916
                """);

        // 삭제·잠금·학습 완료 과목은 조회 대상에서 제외한다.
        assertThat(findCurrentSubjects(MEMBER_ID))
                .extracting(CurrentSubject::getDocumentId)
                .containsExactly(9901L);
    }

    @Test
    void findsOnlyOwnedSubjects() {

        // 두 번째 회원은 자신의 과목만 조회할 수 있다.
        assertThat(findCurrentSubjects(9602L))
                .extracting(
                        CurrentSubject::getDocumentId,
                        CurrentSubject::getProgressId,
                        CurrentSubject::getCurrentSubtopicId)
                .containsExactly(
                        tuple(9905L, 9915L, 9821L));
    }

    private List<CurrentSubject> findCurrentSubjects(long memberId) {

        return new TransactionTemplate(transactionManager)
                .execute(status ->
                        repository.findCurrentSubjectsForUpdate(memberId));
    }
}
