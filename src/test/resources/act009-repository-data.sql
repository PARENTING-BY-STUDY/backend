-- 휴식 완료 통합 테스트용 데이터
-- 딸 9201은 휴식 2회를 완료했으며, 행동칸 9403 완료 시 누적 3회 보상을 검증한다.
-- 딸 9202의 행동칸은 다른 딸의 행동칸 접근 및 횟수 집계 분리를 검증하는 데 사용한다.

INSERT INTO tbl_member (
    member_id, email, nickname, terms_agreed_at,
    privacy_agreed_at, free_hint_next_reset_at
)
VALUES
    (9101, 'rest1@example.test', '휴식테스트1',
     CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    (9102, 'rest2@example.test', '휴식테스트2',
     CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

INSERT INTO tbl_daughter (
    daughter_id, member_id, daughter_name,
    birth_month, birth_day, lifecycle_state,
    current_game_year, current_game_month
)
VALUES
    (9201, 9101, '하나', 1, 1, 'RAISING', 1, 2),
    (9202, 9102, '두리', 1, 1, 'RAISING', 1, 1);

INSERT INTO tbl_month_plan (
    month_plan_id, daughter_id, game_year, game_month, plan_state
)
VALUES
    (9301, 9201, 1, 1, 'COMPLETED'),
    (9302, 9201, 1, 2, 'IN_PROGRESS'),
    (9303, 9202, 1, 1, 'IN_PROGRESS');

INSERT INTO tbl_action_slot (
    slot_id, month_plan_id, slot_no, activity_type, status_code
)
VALUES
    (9401, 9301, 1, 'REST', 'COMPLETED'),
    (9402, 9302, 1, 'REST', 'COMPLETED'),
    (9403, 9302, 2, 'REST', 'NOT_STARTED'),
    (9404, 9303, 1, 'REST', 'COMPLETED');

INSERT INTO tbl_action_result (
    slot_id, stress_delta, affection_delta
)
VALUES
    (9401, -35, 0),
    (9402, -35, 0),
    (9404, -35, 0);