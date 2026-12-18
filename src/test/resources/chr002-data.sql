-- 격리된 Testcontainers DB의 Flyway 스키마에서 딸 생성 테스트에 필요한 데이터만 구성한다.
TRUNCATE TABLE tbl_member, tbl_source RESTART IDENTITY CASCADE;

INSERT INTO tbl_member(member_id, email, nickname, terms_agreed_at, privacy_agreed_at,
                       free_hint_next_reset_at, first_ending_at, gold_balance)
VALUES
    (101, 'new@example.test', '신규회원', '2026-01-01T00:00:00Z', '2026-01-01T00:00:00Z', '2026-12-25T00:00:00Z', NULL, 345),
    (102, 'active@example.test', '육성회원', '2026-01-01T00:00:00Z', '2026-01-01T00:00:00Z', '2026-12-25T00:00:00Z', NULL, 1000),
    (103, 'runaway@example.test', '가출회원', '2026-01-01T00:00:00Z', '2026-01-01T00:00:00Z', '2026-12-25T00:00:00Z', NULL, 1000),
    (104, 'free@example.test', '무료엔딩', '2026-01-01T00:00:00Z', '2026-01-01T00:00:00Z', '2026-12-25T00:00:00Z',
        '2026-12-01T00:00:00Z', 1000),
    (105, 'paid@example.test', '유료엔딩', '2026-01-01T00:00:00Z', '2026-01-01T00:00:00Z', '2026-12-25T00:00:00Z',
        '2026-12-01T00:00:00Z', 777),
    (106, 'expired@example.test', '구독만료', '2026-01-01T00:00:00Z', '2026-01-01T00:00:00Z', '2026-12-25T00:00:00Z',
        '2026-12-01T00:00:00Z', 1000),
    (107, 'reset@example.test', '초기화회원', '2026-01-01T00:00:00Z', '2026-01-01T00:00:00Z', '2026-12-25T00:00:00Z', NULL, 520);

INSERT INTO tbl_daughter(daughter_id, member_id, daughter_name, birth_month, birth_day, lifecycle_state,
                        current_game_year, current_game_month)
VALUES
    (202, 102, '봄', 1, 1, 'RAISING', 1, 1),
    (203, 103, '여름', 6, 1, 'RUNAWAY', 1, 10),
    (204, 104, '가을', 9, 1, 'ENDED', 6, 12),
    (205, 105, '겨울', 12, 1, 'ENDED', 6, 12);

INSERT INTO tbl_subscription_period(member_id, starts_at, ends_at)
VALUES
    (105, '2026-12-10T00:00:00Z', '2027-01-10T00:00:00Z'),
    (106, '2026-11-18T00:00:00Z', '2026-12-18T00:00:00Z');

INSERT INTO tbl_daughter_reset(member_id, request_id, target_daughter_id)
VALUES (107, 'reset-test', 207);

INSERT INTO tbl_source(source_id, content_hash, file_format, size_bytes)
VALUES (105, repeat('a', 64), 'TXT', 10);

INSERT INTO tbl_member_material(material_id, member_id, source_id, material_name)
VALUES (105, 105, 105, '기존 자료');

INSERT INTO tbl_subtopic(subtopic_id, source_id, subtopic_title, sort_no)
VALUES (105, 105, '기존 소주제', 1);

INSERT INTO tbl_subject_progress(progress_id, material_id, current_subtopic_id)
VALUES (105, 105, 105);

INSERT INTO tbl_chapter_unlock(progress_id, subtopic_id, flashcard_reward_granted)
VALUES (105, 105, TRUE);
