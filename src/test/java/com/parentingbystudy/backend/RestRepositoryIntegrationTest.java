package com.parentingbystudy.backend;

import com.parentingbystudy.backend.activity.core.entity.ActionSlotStatus;
import com.parentingbystudy.backend.activity.core.entity.ActivityType;
import com.parentingbystudy.backend.activity.core.repository.ActionResultRepository;
import com.parentingbystudy.backend.activity.core.repository.ActionSlotRepository;
import com.parentingbystudy.backend.schedule.repository.MonthPlanRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "app.jwt.secret=act009-repository-test-secret-32bytes")
@Import(TestcontainersConfiguration.class)
@Transactional
@Sql("/act009-repository-data.sql")
class RestRepositoryIntegrationTest {

    @Autowired
    private ActionSlotRepository actionSlotRepository;

    @Autowired
    private ActionResultRepository actionResultRepository;

    @Autowired
    private MonthPlanRepository monthPlanRepository;

    @Test
    void countsCompletedRestSlots() {
        long count = actionSlotRepository.countCompletedSlots(
                9201L,
                ActivityType.REST,
                ActionSlotStatus.COMPLETED
        );

        assertThat(count).isEqualTo(2L);
    }

    @Test
    void checksPreviousSlotCompletion() {
        assertThat(actionSlotRepository
                .existsByMonthPlanIdAndSlotNoLessThanAndStatusNot(
                        9302L, (short) 2, ActionSlotStatus.COMPLETED))
                .isFalse();

        assertThat(actionSlotRepository
                .existsByMonthPlanIdAndSlotNoLessThanAndStatusNot(
                        9302L, (short) 3, ActionSlotStatus.COMPLETED))
                .isTrue();
    }

    @Test
    void readsSlotAndMonthPlan() {
        assertThat(actionSlotRepository.findBySlotIdForUpdate(9403L))
                .isPresent();

        assertThat(monthPlanRepository.findByMonthPlanIdForUpdate(9302L))
                .isPresent();

        assertThat(actionResultRepository.existsById(9403L))
                .isFalse();
    }
}