-- Flyway가 생성한 격리된 Testcontainers DB에서 인증 테스트용 데이터만 준비한다.
TRUNCATE TABLE tbl_member, tbl_source RESTART IDENTITY CASCADE;

INSERT INTO tbl_member(member_id, email, nickname, terms_agreed_at, privacy_agreed_at, free_hint_next_reset_at)
VALUES
    (1, 'admin@example.com', '관리자', '2026-12-17T00:00:00Z', '2026-12-17T00:00:00Z', '2026-12-25T00:00:00Z'),
    (2, 'user@example.com', '회원', '2026-12-17T00:00:00Z', '2026-12-17T00:00:00Z', '2026-12-25T00:00:00Z');

INSERT INTO tbl_daughter(daughter_id, member_id, daughter_name, birth_month, birth_day, lifecycle_state)
VALUES (11, 1, '봄', 1, 1, 'RAISING'), (22, 2, '여름', 6, 1, 'RAISING');

INSERT INTO tbl_source(source_id, content_hash, file_format, size_bytes)
VALUES (11, repeat('a', 64), 'TXT', 10), (12, repeat('b', 64), 'TXT', 10),
       (13, repeat('c', 64), 'TXT', 10), (22, repeat('d', 64), 'TXT', 10);

INSERT INTO tbl_member_material(material_id, member_id, source_id, material_name, removed_at, quota_locked)
VALUES
    (11, 1, 11, '자료 1', NULL, FALSE),
    (12, 1, 12, '자료 2', NULL, TRUE),
    (13, 1, 13, '삭제 자료', CURRENT_TIMESTAMP, FALSE),
    (22, 2, 22, '다른 회원 자료', NULL, FALSE);

INSERT INTO tbl_archived_note(archived_note_id, material_id, archive_reason)
VALUES (11, 11, 'ENDING_COMPLETED');

INSERT INTO tbl_source_locator(locator_id, source_id, line_start, line_end)
VALUES (11, 11, 1, 1);

INSERT INTO tbl_subtopic(subtopic_id, source_id, subtopic_title, sort_no)
VALUES (11, 11, '테스트 소주제', 1);

INSERT INTO tbl_flashcard(card_id, subtopic_id, term, meaning, locator_id)
VALUES (11, 11, '테스트 용어', '테스트 의미', 11);

INSERT INTO tbl_saved_flashcard(saved_card_id, member_id, card_id, subject_label_at_save)
VALUES (11, 1, 11, '자료 1');

INSERT INTO tbl_subscription_period(member_id, starts_at, ends_at)
VALUES (1, '2026-12-17T00:00:00Z', '2027-01-17T00:00:00Z');
