package com.parentingbystudy.backend.document;

import com.parentingbystudy.backend.document.scheduler.ConceptExtractionScheduler;
import com.parentingbystudy.backend.document.service.ConceptExtractionRunService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.task.TaskSchedulingAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import java.util.concurrent.CountDownLatch;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

// 개념 추출 예약 실행 테스트 (AI-API-002)
@Timeout(20)
class ConceptExtractionSchedulerTest {

    private static final CountDownLatch STARTED = new CountDownLatch(1);
    private static final CountDownLatch RELEASE = new CountDownLatch(1);

    // 1. 응답을 기다려도 다른 예약 작업은 계속 실행
    @Test
    void otherSchedulersKeepRunningWhileWaiting() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(TaskSchedulingAutoConfiguration.class))
                .withUserConfiguration(Config.class)
                .withPropertyValues("spring.threads.virtual.enabled=true",
                        "app.concept-extraction.check-interval=100ms")
                .run(context -> {
                    try {
                        assertThat(STARTED.await(5, SECONDS)).isTrue();
                        assertThat(context.getBean(OtherScheduler.class).runs.await(5, SECONDS)).isTrue();
                    } finally {
                        RELEASE.countDown();
                    }
                });
    }

    // 2. 실행 중이면 다음 회차는 건너뛰고, 끝나면 다시 실행
    @Test
    void skipsWhileRunningAndRunsAgainAfterFinish() {
        ConceptExtractionRunService service = mock(ConceptExtractionRunService.class);
        ConceptExtractionScheduler scheduler = new ConceptExtractionScheduler(service);
        doAnswer(invocation -> {
            scheduler.runPending();
            return null;
        }).doNothing().when(service).runPending();

        scheduler.runPending();
        verify(service, times(1)).runPending();

        scheduler.runPending();
        verify(service, times(2)).runPending();
    }

    // 3. 예외로 끝나도 다음 회차는 실행
    @Test
    void runsAgainAfterException() {
        ConceptExtractionRunService service = mock(ConceptExtractionRunService.class);
        ConceptExtractionScheduler scheduler = new ConceptExtractionScheduler(service);
        doThrow(new IllegalStateException()).doNothing().when(service).runPending();

        assertThatThrownBy(scheduler::runPending).isInstanceOf(IllegalStateException.class);
        scheduler.runPending();

        verify(service, times(2)).runPending();
    }

    @Configuration(proxyBeanMethods = false)
    @EnableScheduling
    static class Config {

        // 응답이 오지 않는 개념 추출
        @Bean
        ConceptExtractionScheduler conceptExtractionScheduler() {
            ConceptExtractionRunService service = mock(ConceptExtractionRunService.class);
            doAnswer(invocation -> {
                STARTED.countDown();
                RELEASE.await();
                return null;
            }).when(service).runPending();
            return new ConceptExtractionScheduler(service);
        }

        @Bean
        OtherScheduler otherScheduler() {
            return new OtherScheduler();
        }
    }

    // 색인처럼 이전 실행이 끝난 뒤 다시 도는 예약 작업
    static class OtherScheduler {
        final CountDownLatch runs = new CountDownLatch(10);

        @Scheduled(fixedDelay = 100)
        void run() {
            if (STARTED.getCount() == 0) {
                runs.countDown();
            }
        }
    }
}
