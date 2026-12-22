-- Testcontainers 테스트 DB에서만 실행
TRUNCATE TABLE tbl_member, tbl_source RESTART IDENTITY CASCADE;

INSERT INTO tbl_member (
    member_id, email, nickname, terms_agreed_at,
    privacy_agreed_at, free_hint_next_reset_at
)
VALUES
    (9601, 'schedule1@example.test', '편성테스트1',
     CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    (9602, 'schedule2@example.test', '편성테스트2',
     CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    (9603, 'schedule3@example.test', '편성테스트3',
     CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    (9604, 'schedule4@example.test', '편성테스트4',
     CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    (9605, 'schedule5@example.test', '편성테스트5',
     CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

INSERT INTO tbl_daughter (
    daughter_id, member_id, daughter_name,
    birth_month, birth_day, lifecycle_state,
    current_game_year, current_game_month
)
VALUES
    (9701, 9601, '하나', 1, 1, 'RAISING', 1, 1),
    (9702, 9602, '두리', 2, 1, 'RAISING', 1, 1),
    (9703, 9603, '세나', 3, 1, 'RUNAWAY', 1, 1),
    (9704, 9604, '네나', 4, 1, 'RAISING', 1, 10),
    (9705, 9605, '다온', 5, 1, 'ENDED', 6, 12);

INSERT INTO tbl_source (
    source_id, content_hash, file_format, size_bytes
)
VALUES
    (9801, repeat('a', 64), 'TXT', 100),
    (9802, repeat('b', 64), 'TXT', 100),
    (9803, repeat('c', 64), 'TXT', 100),
    (9804, repeat('d', 64), 'TXT', 100),
    (9805, repeat('e', 64), 'TXT', 100);

INSERT INTO tbl_member_material (
    material_id, member_id, source_id,
    material_name, removed_at, quota_locked
)
VALUES
    (9901, 9601, 9801, '정상 과목', NULL, FALSE),
    (9902, 9601, 9802, '처리 중 과목', NULL, FALSE),
    (9903, 9601, 9803, '삭제 과목', CURRENT_TIMESTAMP, FALSE),
    (9904, 9601, 9804, '잠금 과목', NULL, TRUE),
    (9905, 9602, 9801, '다른 회원 과목', NULL, FALSE),
    (9906, 9601, 9805, '문항 부족 과목', NULL, FALSE);

INSERT INTO tbl_source_processing_attempt (
    source_id, stage_code, attempt_no,
    status_code, finished_at, applied_at
)
SELECT s.source_id, stage.stage_code, 1,
       'COMPLETED', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM (VALUES (9801), (9805)) AS s(source_id)
         CROSS JOIN (
    VALUES
        ('TEXT_EXTRACTION'),
        ('INDEXING'),
        ('CONCEPT_EXTRACTION'),
        ('CURRICULUM'),
        ('CONTENT_GENERATION')
) AS stage(stage_code);

INSERT INTO tbl_source_processing_attempt (
    source_id, stage_code, attempt_no, status_code
)
VALUES (9802, 'TEXT_EXTRACTION', 1, 'PROCESSING');

INSERT INTO tbl_subtopic (
    subtopic_id, source_id, subtopic_title, sort_no, note_prepared_at
)
VALUES
    (9821, 9801, '정상 소주제', 1, CURRENT_TIMESTAMP),
    (9825, 9805, '문항 부족 소주제', 1, CURRENT_TIMESTAMP);

INSERT INTO tbl_subject_progress (
    progress_id, material_id, current_subtopic_id
)
VALUES
    (9911, 9901, 9821),
    (9912, 9902, NULL),
    (9913, 9903, NULL),
    (9914, 9904, NULL),
    (9915, 9905, 9821),
    (9916, 9906, 9825);

INSERT INTO tbl_source_locator (
    locator_id, source_id, line_start, line_end
)
VALUES
    (9831, 9801, 1, 3),
    (9835, 9805, 1, 1);

INSERT INTO tbl_subtopic_concept (
    subtopic_id, concept_key
)
VALUES
    (9821, 'source:9801:PK'),
    (9821, 'source:9801:FK'),
    (9821, 'source:9801:UQ'),
    (9825, 'source:9805:PK');

INSERT INTO tbl_note_block (
    block_id, subtopic_id, block_no, block_type, render_payload
)
VALUES
    (9841, 9821, 1, 'QA',
     '{"question":"기본키란?","answer":"행을 고유하게 식별하는 키"}'::jsonb),
    (9842, 9821, 2, 'QA',
     '{"question":"외래키란?","answer":"다른 테이블의 키를 참조하는 키"}'::jsonb),
    (9843, 9821, 3, 'QA',
     '{"question":"고유키란?","answer":"중복 값을 제한하는 키"}'::jsonb),
    (9845, 9825, 1, 'QA',
     '{"question":"기본키란?","answer":"행을 고유하게 식별하는 키"}'::jsonb);

INSERT INTO tbl_note_block_evidence (
    block_id, locator_id, evidence_excerpt
)
VALUES
    (9841, 9831, '행을 고유하게 식별하는 키'),
    (9842, 9831, '다른 테이블의 키를 참조하는 키'),
    (9843, 9831, '중복 값을 제한하는 키'),
    (9845, 9835, '행을 고유하게 식별하는 키');

INSERT INTO tbl_flashcard (
    card_id, subtopic_id, term, meaning, locator_id
)
VALUES
    (9851, 9821, '기본키', '행을 고유하게 식별하는 키', 9831),
    (9852, 9821, '외래키', '다른 테이블의 키를 참조하는 키', 9831),
    (9853, 9821, '고유키', '중복 값을 제한하는 키', 9831);

INSERT INTO tbl_question (
    question_id, subtopic_id, concept_keys, question_kind,
    subjective_kind, prompt, truth_answer, model_answer,
    grading_criteria, keywords, hint_block_id
)
VALUES
    (9861, 9821, ARRAY['source:9801:PK'], 'TIMED_OX',
     NULL, '기본키는 행을 식별한다.', TRUE, NULL, NULL, NULL, 9841),
    (9862, 9821, ARRAY['source:9801:FK'], 'TIMED_OX',
     NULL, '외래키는 다른 테이블의 키를 참조한다.', TRUE, NULL, NULL, NULL, 9842),
    (9863, 9821, ARRAY['source:9801:UQ'], 'TIMED_OX',
     NULL, '고유키는 중복 값을 허용한다.', FALSE, NULL, NULL, NULL, 9843),

    (9864, 9821, ARRAY['source:9801:PK'], 'MULTIPLE_CHOICE',
     NULL, '기본키의 역할은?', NULL, NULL, NULL, NULL, 9841),
    (9865, 9821, ARRAY['source:9801:FK'], 'MULTIPLE_CHOICE',
     NULL, '외래키의 역할은?', NULL, NULL, NULL, NULL, 9842),
    (9866, 9821, ARRAY['source:9801:UQ'], 'MULTIPLE_CHOICE',
     NULL, '고유키의 역할은?', NULL, NULL, NULL, NULL, 9843),

    (9867, 9821, ARRAY['source:9801:PK'], 'WRITTEN_ANSWER',
     'DEFINITION', '기본키란 무엇인가요?', NULL,
     '행을 고유하게 식별하는 키', '고유 식별의 의미 설명',
     ARRAY['기본키'], 9841),

    (9868, 9825, ARRAY['source:9805:PK'], 'WRITTEN_ANSWER',
     'DEFINITION', '기본키의 역할은 무엇인가요?', NULL,
     '행을 고유하게 식별하는 키', '고유 식별의 의미 설명',
     ARRAY['기본키'], 9845);

INSERT INTO tbl_question_option (
    question_id, option_no, option_text, is_correct
)
VALUES
    (9864, 1, '행을 고유하게 식별한다.', TRUE),
    (9864, 2, '테이블을 삭제한다.', FALSE),
    (9864, 3, '데이터를 암호화한다.', FALSE),
    (9864, 4, '파일을 저장한다.', FALSE),

    (9865, 1, '다른 테이블의 키를 참조한다.', TRUE),
    (9865, 2, '테이블을 삭제한다.', FALSE),
    (9865, 3, '데이터를 암호화한다.', FALSE),
    (9865, 4, '파일을 저장한다.', FALSE),

    (9866, 1, '중복 값을 제한한다.', TRUE),
    (9866, 2, '테이블을 삭제한다.', FALSE),
    (9866, 3, '데이터를 암호화한다.', FALSE),
    (9866, 4, '파일을 저장한다.', FALSE);

INSERT INTO tbl_question_evidence (question_id, locator_id)
VALUES
    (9861, 9831),
    (9862, 9831),
    (9863, 9831),
    (9864, 9831),
    (9865, 9831),
    (9866, 9831),
    (9867, 9831),
    (9868, 9835);