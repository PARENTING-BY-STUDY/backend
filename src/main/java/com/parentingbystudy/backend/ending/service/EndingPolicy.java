package com.parentingbystudy.backend.ending.service;

import com.parentingbystudy.backend.ending.repository.EndingJudgmentRepository.EndingCatalogEntry;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class EndingPolicy {

    private static final String FREE = "FREE";
    private static final String PAID = "PAID";
    private static final int PERCENT_SCALE = 100;

    private static final int DEMON_KING_MIN_KNOWLEDGE_OR_LOGIC = 100;
    private static final int DEMON_KING_MAX_AFFECTION = 20;
    private static final int DEMON_KING_MIN_STRESS_WITH_LOW_AFFECTION = 160;
    private static final int DEMON_KING_MIN_RUNAWAY_COUNT = 2;
    private static final int DEMON_KING_MIN_STRESS_WITH_RUNAWAYS = 140;

    private static final int QUEEN_MIN_GROWTH_STAT = 150;
    private static final int QUEEN_MIN_AFFECTION = 78;

    private static final int ROYAL_MAGE_MIN_KNOWLEDGE = 175;
    private static final int ROYAL_MAGE_MIN_LOGIC = 115;

    private static final int CHANCELLOR_MIN_LOGIC = 145;
    private static final int CHANCELLOR_MIN_KNOWLEDGE = 130;
    private static final int CHANCELLOR_MIN_AFFECTION = 70;
    private static final int CHANCELLOR_MAX_STRESS = 50;

    private static final int JUDGE_MIN_LOGIC = 155;
    private static final int JUDGE_MIN_AGILITY = 115;
    private static final int JUDGE_MIN_FESTIVAL_A_OR_HIGHER_COUNT = 4;
    private static final int JUDGE_MIN_PINPOINT_PERCENT = 80;

    private static final int KNIGHT_MIN_AGILITY = 170;
    private static final int KNIGHT_MAX_STRESS = 110;

    private static final int WRITER_MIN_SENSITIVITY = 175;
    private static final int WRITER_MIN_KNOWLEDGE = 110;

    private static final int TUTOR_MIN_KNOWLEDGE = 120;
    private static final int TUTOR_MIN_SENSITIVITY = 100;
    private static final int TUTOR_MIN_AFFECTION = 65;

    private static final int FARMER_MIN_PART_TIME_JOB_COUNT = 90;
    private static final int FARMER_MAX_STRESS = 100;

    public Decision decide(EndingInput input, List<EndingCatalogEntry> catalog) {
        Map<EndingCode, EndingCatalogEntry> catalogByCode = indexCatalog(catalog);

        // 직업 조건을 충족한 후보를 판정 우선순위로 정렬한다.
        List<EndingCatalogEntry> candidates = catalogByCode.entrySet().stream()
                .filter(entry -> matches(entry.getKey(), input))
                .map(entry -> entry.getValue())
                .sorted(Comparator.comparingInt(entry -> entry.priority()))
                .toList();

        // 구독 상태에 맞는 최상위 엔딩을 지급한다. 후보가 없으면 무직을 지급한다.
        int grantedEndingId = candidates.stream()
                .filter(entry -> input.paid() || FREE.equals(entry.accessCode()))
                .map(entry -> entry.endingId())
                .findFirst()
                .orElseGet(() -> catalogByCode.get(EndingCode.UNEMPLOYED).endingId());

        // 무료 회원은 조건을 충족한 유료 엔딩 중 최상위 한 건만 잠금 표시한다.
        Integer lockedEndingId = input.paid() ? null : candidates.stream()
                .filter(entry -> PAID.equals(entry.accessCode()))
                .map(entry -> entry.endingId())
                .findFirst()
                .orElse(null);

        return new Decision(grantedEndingId, lockedEndingId);
    }

    private static Map<EndingCode, EndingCatalogEntry> indexCatalog(
            List<EndingCatalogEntry> catalog) {

        Map<EndingCode, EndingCatalogEntry> catalogByCode = new EnumMap<>(EndingCode.class);

        // DB의 직업 코드를 판정 코드로 변환해 엔딩 정의와 연결한다.
        for (EndingCatalogEntry entry : catalog) {
            EndingCode code;
            try {
                code = EndingCode.valueOf(entry.endingCode());
            } catch (IllegalArgumentException exception) {
                throw new IllegalStateException(
                        "판정 규칙에 없는 엔딩 코드입니다. endingCode=" + entry.endingCode(),
                        exception);
            }

            catalogByCode.put(code, entry);
        }

        // 판정에 필요한 엔딩 정의가 DB에 모두 있는지 확인한다.
        EnumSet<EndingCode> missingCodes = EnumSet.allOf(EndingCode.class);
        missingCodes.removeAll(catalogByCode.keySet());
        if (!missingCodes.isEmpty()) {
            throw new IllegalStateException("필수 엔딩 정의가 누락되었습니다. endingCodes=" + missingCodes);
        }

        return catalogByCode;
    }

    // 직업별 컷라인은 기획서 5-2를 따른다. (END-001)
    private static boolean matches(EndingCode code, EndingInput input) {
        return switch (code) {
            case DEMON_KING -> (input.knowledge() >= DEMON_KING_MIN_KNOWLEDGE_OR_LOGIC
                    || input.logic() >= DEMON_KING_MIN_KNOWLEDGE_OR_LOGIC)
                    && ((input.affection() <= DEMON_KING_MAX_AFFECTION
                    && input.stress() >= DEMON_KING_MIN_STRESS_WITH_LOW_AFFECTION)
                    || (input.runawayCount() >= DEMON_KING_MIN_RUNAWAY_COUNT
                    && input.stress() >= DEMON_KING_MIN_STRESS_WITH_RUNAWAYS));
            case QUEEN -> input.knowledge() >= QUEEN_MIN_GROWTH_STAT
                    && input.logic() >= QUEEN_MIN_GROWTH_STAT
                    && input.agility() >= QUEEN_MIN_GROWTH_STAT
                    && input.sensitivity() >= QUEEN_MIN_GROWTH_STAT
                    && input.affection() >= QUEEN_MIN_AFFECTION;
            case ROYAL_MAGE -> input.knowledge() >= ROYAL_MAGE_MIN_KNOWLEDGE
                    && input.logic() >= ROYAL_MAGE_MIN_LOGIC;
            case CHANCELLOR -> input.logic() >= CHANCELLOR_MIN_LOGIC
                    && input.knowledge() >= CHANCELLOR_MIN_KNOWLEDGE
                    && input.affection() >= CHANCELLOR_MIN_AFFECTION
                    && input.stress() <= CHANCELLOR_MAX_STRESS;
            case JUDGE -> input.logic() >= JUDGE_MIN_LOGIC
                    && input.agility() >= JUDGE_MIN_AGILITY
                    && (input.festivalAOrHigherCount() >= JUDGE_MIN_FESTIVAL_A_OR_HIGHER_COUNT
                    || meetsJudgePinpointCutoff(input));
            case KNIGHT -> input.agility() >= KNIGHT_MIN_AGILITY
                    && input.stress() <= KNIGHT_MAX_STRESS;
            case WRITER -> input.sensitivity() >= WRITER_MIN_SENSITIVITY
                    && input.knowledge() >= WRITER_MIN_KNOWLEDGE;
            case TUTOR -> input.knowledge() >= TUTOR_MIN_KNOWLEDGE
                    && input.sensitivity() >= TUTOR_MIN_SENSITIVITY
                    && input.affection() >= TUTOR_MIN_AFFECTION;
            case FARMER -> input.partTimeJobCount() >= FARMER_MIN_PART_TIME_JOB_COUNT
                    && input.stress() <= FARMER_MAX_STRESS;
            case UNEMPLOYED -> false; // 지급 가능한 후보가 없을 때 지급한다.
        };
    }

    // 제출이 없으면 미충족. 반올림 없이 정답 수와 제출 수를 비교한다.
    private static boolean meetsJudgePinpointCutoff(EndingInput input) {
        return input.pinpointSubmittedCount() > 0
                && input.pinpointCorrectCount() * PERCENT_SCALE
                >= input.pinpointSubmittedCount() * JUDGE_MIN_PINPOINT_PERCENT;
    }

    // 엔딩 판정에 사용하는 최종 스탯, 활동 기록, 구독 상태.
    public record EndingInput(
            int knowledge,                 // 지식
            int logic,                     // 논리
            int agility,                   // 순발력
            int sensitivity,               // 감수성
            int affection,                 // 호감도
            int stress,                    // 스트레스
            long runawayCount,             // 누적 가출 횟수
            long partTimeJobCount,         // 완료한 아르바이트 횟수
            long festivalAOrHigherCount,   // 수확제 A등급 이상 횟수
            long pinpointCorrectCount,     // 딸의 핀포인트 정답 수
            long pinpointSubmittedCount,   // 딸이 실제 제출한 핀포인트 문제 수
            boolean paid                   // 판정 당시 유료 구독 여부
    ) {
    }

    // 엔딩 판정에서 선택한 지급·잠금 결과.
    public record Decision(
            int grantedEndingId,  // 실제 지급할 엔딩 번호
            Integer lockedEndingId // 잠금 표시할 엔딩 번호. 없으면 null
    ) {
    }

    // 판정 규칙이 지원하는 직업 코드. DB의 ending_code와 일치해야 한다.
    private enum EndingCode {
        DEMON_KING,
        QUEEN,
        ROYAL_MAGE,
        CHANCELLOR,
        JUDGE,
        KNIGHT,
        WRITER,
        TUTOR,
        FARMER,
        UNEMPLOYED
    }
}
