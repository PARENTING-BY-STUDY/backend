package com.parentingbystudy.backend.ending.service;

import com.parentingbystudy.backend.ending.repository.EndingJudgmentRepository.EndingCatalogEntry;
import com.parentingbystudy.backend.ending.service.EndingPolicy.Decision;
import com.parentingbystudy.backend.ending.service.EndingPolicy.EndingInput;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EndingPolicyTest {

    private final EndingPolicy endingPolicy = new EndingPolicy();

    // 실제 엔딩 카탈로그의 직업별 우선순위와 지급 구분을 따른다. (END-API-001)
    private static final List<EndingCatalogEntry> CATALOG = List.of(
            new EndingCatalogEntry(1, "DEMON_KING", "마왕", "S", 0, "PAID"),
            new EndingCatalogEntry(2, "QUEEN", "여왕", "S", 1, "PAID"),
            new EndingCatalogEntry(3, "ROYAL_MAGE", "왕궁마법사", "A", 2, "PAID"),
            new EndingCatalogEntry(4, "CHANCELLOR", "재상", "A", 3, "PAID"),
            new EndingCatalogEntry(5, "JUDGE", "재판관", "B", 4, "PAID"),
            new EndingCatalogEntry(6, "KNIGHT", "기사", "C", 5, "PAID"),
            new EndingCatalogEntry(7, "WRITER", "작가", "D", 6, "FREE"),
            new EndingCatalogEntry(8, "TUTOR", "가정교사", "D", 7, "FREE"),
            new EndingCatalogEntry(9, "FARMER", "농부", "E", 8, "FREE"),
            new EndingCatalogEntry(10, "UNEMPLOYED", "무직", "F", 9, "FREE")
    );

    @ParameterizedTest
    @DisplayName("지식 또는 논리와 호감도, 스트레스, 가출 횟수에 따라 마왕을 판정한다")
    @CsvSource({
            // 지식, 논리, 호감도, 스트레스, 가출 횟수, 지급 엔딩
            "100, 0,   20, 160, 0, 1",
            "0,   100, 20, 160, 0, 1",
            "100, 0,   50, 140, 2, 1",
            "0,   100, 50, 140, 2, 1",
            "99,  99,  20, 160, 0, 10",
            "100, 0,   21, 160, 0, 10",
            "100, 0,   20, 159, 0, 10",
            "100, 0,   50, 140, 1, 10",
            "100, 0,   50, 139, 2, 10"
    })
    void judgesDemonKing(int knowledge, int logic, int affection,
                         int stress, long runawayCount, int expectedEndingId) {
        EndingInput input = new EndingInput(
                knowledge, logic, 0, 0, affection, stress,
                runawayCount, 0, 0, 0, 0, true
        );

        Decision decision = endingPolicy.decide(input, CATALOG);

        assertThat(decision.grantedEndingId()).isEqualTo(expectedEndingId);
        assertThat(decision.lockedEndingId()).isNull();
    }

    @ParameterizedTest
    @DisplayName("직업별 스탯 조건과 경계값에 따라 엔딩을 판정한다")
    @CsvSource({
            // 지식, 논리, 순발력, 감수성, 호감도, 스트레스, 지급 엔딩

            // 여왕
            "150, 150, 150, 150, 78, 51, 2",
            "149, 150, 150, 150, 78, 51, 8",
            "150, 149, 150, 150, 78, 51, 8",
            "150, 150, 149, 150, 78, 51, 8",
            "150, 150, 150, 149, 78, 51, 8",
            "150, 150, 150, 150, 77, 51, 8",

            // 왕궁마법사
            "175, 115, 0, 0, 50, 0, 3",
            "174, 115, 0, 0, 50, 0, 10",
            "175, 114, 0, 0, 50, 0, 10",

            // 재상
            "130, 145, 0, 0, 70, 50, 4",
            "129, 145, 0, 0, 70, 50, 10",
            "130, 144, 0, 0, 70, 50, 10",
            "130, 145, 0, 0, 69, 50, 10",
            "130, 145, 0, 0, 70, 51, 10",

            // 기사
            "0, 0, 170, 0, 50, 110, 6",
            "0, 0, 169, 0, 50, 110, 10",
            "0, 0, 170, 0, 50, 111, 10",

            // 작가
            "110, 0, 0, 175, 50, 0, 7",
            "109, 0, 0, 175, 50, 0, 10",
            "110, 0, 0, 174, 50, 0, 10",

            // 가정교사
            "120, 0, 0, 100, 65, 0, 8",
            "119, 0, 0, 100, 65, 0, 10",
            "120, 0, 0, 99, 65, 0, 10",
            "120, 0, 0, 100, 64, 0, 10"
    })
    void judgesEndingByStats(int knowledge, int logic, int agility,
                             int sensitivity, int affection, int stress,
                             int expectedEndingId) {
        EndingInput input = new EndingInput(
                knowledge, logic, agility, sensitivity, affection, stress,
                0, 0, 0, 0, 0, true
        );

        Decision decision = endingPolicy.decide(input, CATALOG);

        assertThat(decision.grantedEndingId()).isEqualTo(expectedEndingId);
        assertThat(decision.lockedEndingId()).isNull();
    }

    @ParameterizedTest
    @DisplayName("재판관은 스탯과 수확제 또는 핀포인트 조건을 충족해야 한다")
    @CsvSource({
            // 논리, 순발력, 수확제 A 이상 횟수, 정답 수, 제출 수, 지급 엔딩
            "155, 115, 4, 0, 0, 5",
            "155, 115, 3, 0, 0, 10",
            "155, 115, 0, 4, 5, 5",
            "155, 115, 0, 5, 5, 5",
            "155, 115, 0, 3, 5, 10",
            "155, 115, 0, 0, 0, 10",
            "155, 115, 4, 0, 5, 5",
            "154, 115, 4, 4, 5, 10",
            "155, 114, 4, 4, 5, 10",

            // 약 79.59%는 반올림하지 않으므로 미충족
            "155, 115, 0, 39, 49, 10"
    })
    void judgesJudge(int logic, int agility, long festivalCount,
                     long correctCount, long submittedCount, int expectedEndingId) {
        EndingInput input = new EndingInput(
                0, logic, agility, 0, 50, 0,
                0, 0, festivalCount, correctCount, submittedCount, true
        );

        Decision decision = endingPolicy.decide(input, CATALOG);

        assertThat(decision.grantedEndingId()).isEqualTo(expectedEndingId);
        assertThat(decision.lockedEndingId()).isNull();
    }

    @ParameterizedTest
    @DisplayName("아르바이트 90회 이상이고 스트레스가 100 이하이면 농부를 지급한다")
    @CsvSource({
            // 아르바이트 횟수, 스트레스, 지급 엔딩
            "90, 100, 9",
            "89, 100, 10",
            "90, 101, 10",
            "91, 99, 9"
    })
    void judgesFarmer(long partTimeJobCount, int stress, int expectedEndingId) {
        EndingInput input = new EndingInput(
                0, 0, 0, 0, 50, stress,
                0, partTimeJobCount, 0, 0, 0, false
        );

        Decision decision = endingPolicy.decide(input, CATALOG);

        assertThat(decision.grantedEndingId()).isEqualTo(expectedEndingId);
        assertThat(decision.lockedEndingId()).isNull();
    }

    @Test
    @DisplayName("유료 회원은 조건을 충족한 최상위 엔딩을 지급받고 잠금 엔딩은 없다")
    void grantsHighestPriorityEndingToPaidMember() {
        EndingInput input = new EndingInput(
                180, 160, 180, 180, 90, 30,
                0, 100, 4, 8, 10, true
        );

        Decision decision = endingPolicy.decide(input, CATALOG);

        assertThat(decision.grantedEndingId()).isEqualTo(2);
        assertThat(decision.lockedEndingId()).isNull();
    }

    @Test
    @DisplayName("무료 회원은 최상위 무료 엔딩을 지급받고 최상위 유료 엔딩만 잠금 표시한다")
    void grantsFreeEndingAndLocksHighestPaidEnding() {
        EndingInput input = new EndingInput(
                180, 160, 180, 180, 90, 30,
                0, 100, 4, 8, 10, false
        );

        Decision decision = endingPolicy.decide(input, CATALOG);

        assertThat(decision.grantedEndingId()).isEqualTo(7);
        assertThat(decision.lockedEndingId()).isEqualTo(2);
    }

    @Test
    @DisplayName("무료 회원이 유료 직업 조건만 충족하면 무직을 지급하고 유료 엔딩을 잠금 표시한다")
    void grantsUnemployedWhenOnlyPaidEndingMatches() {
        EndingInput input = new EndingInput(
                175, 115, 0, 0, 50, 0,
                0, 0, 0, 0, 0, false
        );

        Decision decision = endingPolicy.decide(input, CATALOG);

        assertThat(decision.grantedEndingId()).isEqualTo(10);
        assertThat(decision.lockedEndingId()).isEqualTo(3);
    }

    @Test
    @DisplayName("충족하는 직업 조건이 없으면 무직을 지급하고 잠금 엔딩은 없다")
    void grantsUnemployedWhenNoEndingMatches() {
        EndingInput input = new EndingInput(
                0, 0, 0, 0, 50, 0,
                0, 0, 0, 0, 0, false
        );

        Decision decision = endingPolicy.decide(input, CATALOG);

        assertThat(decision.grantedEndingId()).isEqualTo(10);
        assertThat(decision.lockedEndingId()).isNull();
    }

    @Test
    @DisplayName("엔딩 목록의 조회 순서와 관계없이 카탈로그의 우선순위를 따른다")
    void usesCatalogPriorityRegardlessOfListOrder() {
        EndingInput input = new EndingInput(
                180, 160, 180, 180, 90, 30,
                0, 100, 4, 8, 10, true
        );

        Decision decision = endingPolicy.decide(input, CATALOG.reversed());

        assertThat(decision.grantedEndingId()).isEqualTo(2);
        assertThat(decision.lockedEndingId()).isNull();
    }

    @Test
    @DisplayName("필수 엔딩 정의가 누락되면 예외가 발생한다")
    void throwsWhenRequiredEndingIsMissing() {
        List<EndingCatalogEntry> catalog = new ArrayList<>(CATALOG);
        catalog.removeIf(entry -> entry.endingCode().equals("QUEEN"));

        EndingInput input = new EndingInput(
                0, 0, 0, 0, 50, 0,
                0, 0, 0, 0, 0, false
        );

        assertThatThrownBy(() -> endingPolicy.decide(input, catalog))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("QUEEN");
    }

    @Test
    @DisplayName("판정 규칙에 없는 엔딩 코드가 존재하면 예외가 발생한다")
    void throwsWhenUnknownEndingCodeExists() {
        List<EndingCatalogEntry> catalog = new ArrayList<>(CATALOG);
        catalog.add(new EndingCatalogEntry(11, "UNKNOWN", "미등록", "F", 10, "FREE"));

        EndingInput input = new EndingInput(
                0, 0, 0, 0, 50, 0,
                0, 0, 0, 0, 0, false
        );

        assertThatThrownBy(() -> endingPolicy.decide(input, catalog))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("UNKNOWN");
    }
}