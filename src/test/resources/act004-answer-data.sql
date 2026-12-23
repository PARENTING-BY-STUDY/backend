-- 4지선다 답안 처리 통합 테스트용 데이터 (ACT-API-004)
-- Testcontainers의 격리된 테스트 DB에서 각 테스트 실행 전에 사용한다.
TRUNCATE TABLE tbl_member, tbl_source RESTART IDENTITY CASCADE;

-- 회원별 게임 및 과목 접근 권한을 검증하기 위한 데이터 (ACT-API-004)
INSERT INTO tbl_member (
    member_id, email, nickname, terms_agreed_at,
    privacy_agreed_at, free_hint_next_reset_at
)
VALUES
    (4101, 'choice1@example.test', '객관식테스트1',
     CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    (4102, 'choice2@example.test', '객관식테스트2',
     CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

-- 정답과 오답의 스트레스 변화량을 확인하기 위해 초기 스트레스를 50으로 설정한다. (ACT-API-004)
INSERT INTO tbl_daughter (
    daughter_id, member_id, daughter_name,
    birth_month, birth_day, lifecycle_state,
    current_game_year, current_game_month, stress
)
VALUES
    (4201, 4101, '하나', 1, 1, 'RAISING', 1, 1, 50),
    (4202, 4102, '두리', 2, 1, 'RAISING', 1, 1, 50);

INSERT INTO tbl_emotion_assessment (
    emotion_assessment_id, daughter_id, emotion_code, game_year, game_month
)
VALUES
    (4211, 4201, 'NEUTRAL', 1, 1),
    (4212, 4202, 'NEUTRAL', 1, 1);

-- 동일한 원본 자료라도 회원별 과목과 학습 진도는 구분한다.
INSERT INTO tbl_source (
    source_id, content_hash, file_format, size_bytes
)
VALUES
    (4301, repeat('a', 64), 'TXT', 100);

INSERT INTO tbl_member_material (
    material_id, member_id, source_id,
    material_name, removed_at, quota_locked
)
VALUES
    (4401, 4101, 4301, '데이터베이스', NULL, FALSE),
    (4402, 4102, 4301, '데이터베이스', NULL, FALSE);

-- 초기 자료 처리 단계가 모두 완료된 READY 과목을 구성한다. (DOC-API-017, ACT-API-004)
INSERT INTO tbl_source_processing_attempt (
    source_id, stage_code, attempt_no,
    status_code, finished_at, applied_at
)
VALUES
    (4301, 'TEXT_EXTRACTION', 1, 'COMPLETED',
     CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    (4301, 'INDEXING', 1, 'COMPLETED',
     CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    (4301, 'CONCEPT_EXTRACTION', 1, 'COMPLETED',
     CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    (4301, 'CURRICULUM', 1, 'COMPLETED',
     CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    (4301, 'CONTENT_GENERATION', 1, 'COMPLETED',
     CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

INSERT INTO tbl_subtopic (
    subtopic_id, source_id, subtopic_title,
    sort_no, note_prepared_at
)
VALUES
    (4501, 4301, '데이터베이스 키', 1, CURRENT_TIMESTAMP);

INSERT INTO tbl_source_locator (
    locator_id, source_id, line_start, line_end
)
VALUES
    (4511, 4301, 1, 3);

INSERT INTO tbl_subtopic_concept (
    subtopic_id, concept_key
)
VALUES
    (4501, 'source:4301:PK'),
    (4501, 'source:4301:FK'),
    (4501, 'source:4301:UQ');

INSERT INTO tbl_note_block (
    block_id, subtopic_id, block_no, block_type, render_payload
)
VALUES
    (4521, 4501, 1, 'SUMMARY',
     '{"content":"기본키, 외래키, 고유키의 개념과 역할"}'::jsonb);

INSERT INTO tbl_note_block_evidence (
    block_id, locator_id, evidence_excerpt
)
VALUES
    (4521, 4511, '기본키, 외래키, 고유키의 개념과 역할');

INSERT INTO tbl_subject_progress (
    progress_id, material_id, current_subtopic_id
)
VALUES
    (4601, 4401, 4501),
    (4602, 4402, 4501);

INSERT INTO tbl_chapter_unlock (
    progress_id, subtopic_id
)
VALUES
    (4601, 4501),
    (4602, 4501);

-- 첫 행동칸을 시작한 월간 일정은 진행 중 상태로 유지된다. (SCH-API-001, ACT-API-002)
INSERT INTO tbl_month_plan (
    month_plan_id, daughter_id, game_year, game_month, plan_state
)
VALUES
    (4701, 4201, 1, 1, 'IN_PROGRESS'),
    (4702, 4202, 1, 1, 'IN_PROGRESS');

-- 첫 번째 행동칸에서 4지선다 퀴즈가 진행 중인 상태를 구성한다. (ACT-API-002)
INSERT INTO tbl_action_slot (
    slot_id, month_plan_id, slot_no, activity_type,
    progress_id, subtopic_id, status_code,
    initial_stress, start_emotion_id
)
VALUES
    (4801, 4701, 1, 'MULTIPLE_CHOICE',
     4601, 4501, 'IN_PROGRESS', 50, 4211),
    (4802, 4702, 1, 'MULTIPLE_CHOICE',
     4602, 4501, 'IN_PROGRESS', 50, 4212),

    (4803, 4701, 2, 'REST',
     NULL, NULL, 'NOT_STARTED', NULL, NULL),
    (4804, 4701, 3, 'REST',
     NULL, NULL, 'NOT_STARTED', NULL, NULL),

    (4805, 4702, 2, 'REST',
     NULL, NULL, 'NOT_STARTED', NULL, NULL),
    (4806, 4702, 3, 'REST',
     NULL, NULL, 'NOT_STARTED', NULL, NULL);

-- 4지선다 문제은행의 기본 문항 3개를 준비한다. (DOC-004, ACT-API-002)
INSERT INTO tbl_question (
    question_id, subtopic_id, concept_keys, question_kind,
    prompt, hint_block_id
)
VALUES
    (4901, 4501, ARRAY['source:4301:PK'], 'MULTIPLE_CHOICE',
     '기본키의 역할은 무엇인가요?', 4521),

    (4902, 4501, ARRAY['source:4301:FK'], 'MULTIPLE_CHOICE',
     '외래키의 역할은 무엇인가요?', 4521),

    (4903, 4501, ARRAY['source:4301:UQ'], 'MULTIPLE_CHOICE',
     '고유키의 역할은 무엇인가요?', 4521);

INSERT INTO tbl_question_evidence (
    question_id, locator_id
)
VALUES
    (4901, 4511),
    (4902, 4511),
    (4903, 4511);

-- 문항마다 보기 4개와 정답 1개를 구성한다. (DOC-004, ACT-004)
INSERT INTO tbl_question_option (
    question_id, option_no, option_text, is_correct
)
VALUES
    (4901, 1, '행을 고유하게 식별한다.', TRUE),
    (4901, 2, '다른 테이블을 삭제한다.', FALSE),
    (4901, 3, '모든 데이터를 암호화한다.', FALSE),
    (4901, 4, '중복된 행을 생성한다.', FALSE),

    (4902, 1, '데이터를 압축한다.', FALSE),
    (4902, 2, '다른 테이블의 키를 참조한다.', TRUE),
    (4902, 3, '중복된 행을 생성한다.', FALSE),
    (4902, 4, '테이블의 이름을 변경한다.', FALSE),

    (4903, 1, '모든 값을 삭제한다.', FALSE),
    (4903, 2, '데이터를 암호화한다.', FALSE),
    (4903, 3, '중복 값을 제한한다.', TRUE),
    (4903, 4, '다른 테이블을 삭제한다.', FALSE);

-- 행동칸별 출제 문항 3개를 생성하고 첫 문항만 개시한다. (ACT-API-002, ACT-API-004)
INSERT INTO tbl_slot_question (
    slot_question_id, slot_id, original_question_id,
    question_no, prompt_at_issue, opened_at
)
VALUES
    (4951, 4801, 4901, 1,
     '기본키의 역할은 무엇인가요?', CURRENT_TIMESTAMP),
    (4952, 4801, 4902, 2,
     '외래키의 역할은 무엇인가요?', NULL),
    (4953, 4801, 4903, 3,
     '고유키의 역할은 무엇인가요?', NULL),

    (4954, 4802, 4901, 1,
     '기본키의 역할은 무엇인가요?', CURRENT_TIMESTAMP),
    (4955, 4802, 4902, 2,
     '외래키의 역할은 무엇인가요?', NULL),
    (4956, 4802, 4903, 3,
     '고유키의 역할은 무엇인가요?', NULL);

-- 출제 당시 보기 문구, 표시 순서 및 정답 여부를 별도로 저장한다. (ACT-API-002, ACT-API-004)
INSERT INTO tbl_slot_option (
    slot_option_id, slot_question_id, display_no,
    option_text_at_issue, correct_at_issue
)
SELECT
    q.slot_question_id * 10 + o.option_no,
    q.slot_question_id,
    o.option_no,
    o.option_text,
    o.is_correct
FROM tbl_slot_question q
         JOIN tbl_question_option o
              ON o.question_id = q.original_question_id
WHERE q.slot_id IN (4801, 4802);