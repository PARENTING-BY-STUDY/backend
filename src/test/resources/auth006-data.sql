-- 격리된 Testcontainers DB에서 내 진입 상태의 각 분기를 검증한다.
TRUNCATE TABLE tbl_member, tbl_ending_catalog RESTART IDENTITY CASCADE;

INSERT INTO tbl_member(member_id, email, nickname, terms_agreed_at, privacy_agreed_at,
                       free_hint_next_reset_at, first_ending_at)
SELECT member_id, 'entry' || member_id || '@example.test', '진입회원' || member_id,
       '2026-01-01T00:00:00Z', '2026-01-01T00:00:00Z', '2026-12-25T00:00:00Z',
       CASE WHEN member_id IN (104, 105, 106, 107, 108, 109, 111, 112)
            THEN '2026-12-01T00:00:00Z'::timestamptz END
FROM generate_series(101, 114) AS member_id;

INSERT INTO tbl_daughter(daughter_id, member_id, daughter_name, birth_month, birth_day, lifecycle_state)
VALUES
    (202, 102, '봄', 1, 1, 'RAISING'),
    (203, 103, '여름', 6, 1, 'RUNAWAY'),
    (204, 104, '가을', 9, 1, 'ENDED'),
    (205, 105, '겨울', 12, 1, 'ENDED'),
    (206, 106, '하나', 1, 1, 'ENDED'),
    (207, 107, '다온', 1, 1, 'ENDED'),
    (208, 108, '나래', 1, 1, 'RAISING'),
    (218, 108, '이전딸', 1, 1, 'ENDED'),
    (209, 109, '새봄', 1, 1, 'RAISING'),
    (219, 109, '이전딸', 1, 1, 'ENDED'),
    (212, 112, '도담', 1, 1, 'ENDED'),
    (213, 113, '해나', 1, 1, 'ENDED'),
    (214, 114, '온유', 1, 1, 'ENDED');

INSERT INTO tbl_ending_catalog(ending_id, ending_code, ending_name, grade_code, priority, access_code)
VALUES (1, 'WRITER', '작가', 'D', 6, 'FREE');

INSERT INTO tbl_daughter_ending(daughter_id, granted_ending_id, subscription_at_judgment, judged_at)
VALUES
    (204, 1, 'FREE', '2026-12-01T00:00:00Z'),
    (205, 1, 'PAID', '2026-12-01T00:00:00Z'),
    (206, 1, 'PAID', '2026-12-01T00:00:00Z'),
    (207, 1, 'FREE', '2026-12-01T00:00:00Z'),
    (218, 1, 'FREE', '2026-12-01T00:00:00Z'),
    (219, 1, 'PAID', '2026-12-01T00:00:00Z'),
    (212, 1, 'FREE', '2026-12-01T00:00:00Z'),
    (213, 1, 'FREE', '2026-12-01T00:00:00Z');

-- 시작 시각 포함, 종료 시각 미포함 및 미래 구독을 각각 검증한다.
INSERT INTO tbl_subscription_period(member_id, starts_at, ends_at)
VALUES
    (105, '2026-12-10T00:00:00Z', '2027-01-10T00:00:00Z'),
    (106, '2026-11-18T00:00:00Z', '2026-12-18T00:00:00Z'),
    (107, '2026-12-19T00:00:00Z', '2027-01-18T00:00:00Z'),
    (109, '2026-12-10T00:00:00Z', '2027-01-10T00:00:00Z'),
    (112, '2026-12-18T00:00:00Z', '2027-01-17T00:00:00Z');

INSERT INTO tbl_withdrawal(member_id, requested_at, purge_not_before, cancelled_at)
VALUES
    (109, '2026-12-18T00:00:00Z', '2026-12-25T00:00:00Z', NULL),
    (110, '2026-12-10T00:00:00Z', '2026-12-17T00:00:00Z', '2026-12-11T00:00:00Z');
