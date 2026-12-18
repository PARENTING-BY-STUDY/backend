-- 05_seed_mvp.sql | 실제 개발용 테스트 상태. 비밀번호 Usertest!123 (bcrypt), 테스트 전용.
BEGIN;
SET LOCAL search_path TO public;
INSERT INTO tbl_member (member_id, email, nickname, joined_at, terms_agreed_at, privacy_agreed_at, last_login_at, free_hint_next_reset_at, free_hints_used_in_cycle, gold_balance) VALUES
    (1001, 'new@example.test', 'new', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + interval '23 hours', 0, 1000),
    (1002, 'learner@example.test', 'learner', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + interval '23 hours', 2, 1167),
    (1003, 'retry@example.test', 'retry', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + interval '23 hours', 0, 1000),
    (1004, 'bingo@example.test', 'bingo', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + interval '23 hours', 0, 1000),
    (1005, 'runaway@example.test', 'runaway', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + interval '23 hours', 0, 1034),
    (1006, 'failed@example.test', 'failed', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + interval '23 hours', 0, 1000),
    (1007, 'waiting@example.test', 'waiting', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + interval '23 hours', 0, 1000),
    (1008, 'pinpoint@example.test', 'pinpoint', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + interval '23 hours', 0, 1000),
    (1009, 'bell@example.test', 'bell', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + interval '23 hours', 0, 1000),
    (1010, 'word@example.test', 'word', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + interval '23 hours', 0, 1000),
    (1011, 'archive@example.test', 'archive', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + interval '23 hours', 0, 1000),
    (1012, 'timer@example.test', 'timer', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + interval '23 hours', 0, 1000),
    (1013, 'processing@example.test', 'processing', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP - interval '25 hours', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + interval '23 hours', 0, 1000);

INSERT INTO tbl_member_auth(member_id,password_hash,login_provider) SELECT member_id, crypt('Usertest!123',gen_salt('bf',10)), 'EMAIL' FROM tbl_member WHERE member_id BETWEEN 1001 AND 1013;
INSERT INTO tbl_source (source_id, content_hash, file_format, size_bytes, original_storage_key) VALUES
    (2001, 'b7d549945d2733d8353ad52abfd387c2edafc69d03c60e7d7982a38cf5cf843f', 'TXT', 641, 'fixtures/db-basics.txt'),
    (2003, '615121aa932548a5fa13075436fd9b79ede65f5597b1b6468d418c50e1f0e6a9', 'TXT', 80, 'fixtures/db-retry.txt'),
    (2004, 'df1833078c0b5fd3fb51192aab6ebe53ec3b6428e78db304cf78f80655b9e845', 'TXT', 77, 'fixtures/db-processing.txt');

INSERT INTO tbl_source_processing_attempt (source_attempt_id, source_id, stage_code, attempt_no, status_code, failure_reason, failure_code, started_at, finished_at, applied_at) VALUES
    (2201, 2001, 'TEXT_EXTRACTION', 1, 'COMPLETED', NULL, NULL, CURRENT_TIMESTAMP - interval '2 days', CURRENT_TIMESTAMP - interval '2 days', CURRENT_TIMESTAMP - interval '2 days'),
    (2202, 2001, 'INDEXING', 1, 'COMPLETED', NULL, NULL, CURRENT_TIMESTAMP - interval '2 days', CURRENT_TIMESTAMP - interval '2 days', CURRENT_TIMESTAMP - interval '2 days'),
    (2203, 2001, 'CONCEPT_EXTRACTION', 1, 'COMPLETED', NULL, NULL, CURRENT_TIMESTAMP - interval '2 days', CURRENT_TIMESTAMP - interval '2 days', CURRENT_TIMESTAMP - interval '2 days'),
    (2204, 2001, 'CURRICULUM', 1, 'COMPLETED', NULL, NULL, CURRENT_TIMESTAMP - interval '2 days', CURRENT_TIMESTAMP - interval '2 days', CURRENT_TIMESTAMP - interval '2 days'),
    (2205, 2001, 'CONTENT_GENERATION', 1, 'COMPLETED', NULL, NULL, CURRENT_TIMESTAMP - interval '2 days', CURRENT_TIMESTAMP - interval '2 days', CURRENT_TIMESTAMP - interval '2 days'),
    (2211, 2003, 'TEXT_EXTRACTION', 1, 'COMPLETED', NULL, NULL, CURRENT_TIMESTAMP - interval '2 hours', CURRENT_TIMESTAMP - interval '2 hours', CURRENT_TIMESTAMP - interval '2 hours'),
    (2212, 2003, 'INDEXING', 1, 'FAILED', '테스트 임베딩 장애', 'AI_SERVICE_UNAVAILABLE', CURRENT_TIMESTAMP - interval '2 hours', CURRENT_TIMESTAMP - interval '1 hour', CURRENT_TIMESTAMP - interval '1 hour'),
    (2213, 2003, 'INDEXING', 2, 'FAILED', '테스트 임베딩 장애', 'AI_SERVICE_UNAVAILABLE', CURRENT_TIMESTAMP - interval '2 hours', CURRENT_TIMESTAMP - interval '1 hour', CURRENT_TIMESTAMP - interval '1 hour'),
    (2214, 2003, 'INDEXING', 3, 'FAILED', '테스트 임베딩 장애', 'AI_SERVICE_UNAVAILABLE', CURRENT_TIMESTAMP - interval '2 hours', CURRENT_TIMESTAMP - interval '1 hour', CURRENT_TIMESTAMP - interval '1 hour'),
    (2215, 2003, 'INDEXING', 4, 'FAILED', '테스트 임베딩 장애', 'AI_SERVICE_UNAVAILABLE', CURRENT_TIMESTAMP - interval '2 hours', CURRENT_TIMESTAMP - interval '1 hour', CURRENT_TIMESTAMP - interval '1 hour'),
    (2216, 2004, 'TEXT_EXTRACTION', 1, 'COMPLETED', NULL, NULL, CURRENT_TIMESTAMP - interval '10 minutes', CURRENT_TIMESTAMP - interval '10 minutes', CURRENT_TIMESTAMP - interval '10 minutes'),
    (2217, 2004, 'INDEXING', 1, 'PROCESSING', NULL, NULL, CURRENT_TIMESTAMP - interval '2 minutes', NULL, NULL);

INSERT INTO tbl_source_locator (locator_id, source_id, line_start, line_end) VALUES
    (2301, 2001, 1, 1),
    (2302, 2001, 2, 2),
    (2303, 2001, 3, 3),
    (2304, 2001, 4, 4),
    (2305, 2001, 5, 5),
    (2306, 2001, 6, 6),
    (2307, 2001, 7, 7),
    (2308, 2001, 8, 8),
    (2309, 2001, 9, 9);

INSERT INTO tbl_source_chunk (chunk_id, locator_id, chunk_text) VALUES
    (2301, 2301, '기본키는 테이블의 각 행을 고유하게 식별하며 NULL을 허용하지 않는다.'),
    (2302, 2302, '외래키는 다른 테이블의 기본키 또는 고유키를 참조하여 데이터 관계를 보장한다.'),
    (2303, 2303, '고유키는 중복 값을 제한한다.'),
    (2304, 2304, 'SELECT는 지정한 테이블에서 데이터를 조회한다.'),
    (2305, 2305, 'WHERE는 조건을 만족하는 행을 선택한다.'),
    (2306, 2306, 'JOIN은 관계를 이용하여 여러 테이블의 데이터를 결합한다.'),
    (2307, 2307, '트랜잭션은 관련 작업을 하나의 단위로 처리한다.'),
    (2308, 2308, 'COMMIT은 트랜잭션의 변경 결과를 확정한다.'),
    (2309, 2309, 'ROLLBACK은 아직 확정되지 않은 트랜잭션 변경을 취소한다.');

INSERT INTO tbl_subtopic (subtopic_id, source_id, subtopic_title, sort_no, note_prepared_at) VALUES
    (2101, 2001, '키와 무결성', 1, CURRENT_TIMESTAMP - interval '2 days'),
    (2102, 2001, 'SQL 조회', 2, CURRENT_TIMESTAMP - interval '2 days'),
    (2103, 2001, '트랜잭션', 3, CURRENT_TIMESTAMP - interval '2 days');

INSERT INTO tbl_subtopic_concept (subtopic_id, concept_key) VALUES
    (2101, 'source:2001:PK'),
    (2101, 'source:2001:FK'),
    (2101, 'source:2001:UQ'),
    (2102, 'source:2001:SELECT'),
    (2102, 'source:2001:WHERE'),
    (2102, 'source:2001:JOIN'),
    (2103, 'source:2001:TRANSACTION'),
    (2103, 'source:2001:COMMIT'),
    (2103, 'source:2001:ROLLBACK');

INSERT INTO tbl_note_block (block_id, subtopic_id, block_no, block_type, render_payload) VALUES
    (2401, 2101, 1, 'QA', '{"question":"기본키의 의미는 무엇인가요?","answer":"기본키는 테이블의 각 행을 고유하게 식별하며 NULL을 허용하지 않는다.","content":"기본키 → 기본키는 테이블의 각 행을 고유하게 식별하며 NULL을 허용하지 않는다."}'::jsonb),
    (2402, 2101, 2, 'QA', '{"question":"외래키의 의미는 무엇인가요?","answer":"외래키는 다른 테이블의 기본키 또는 고유키를 참조하여 데이터 관계를 보장한다.","content":"외래키 → 외래키는 다른 테이블의 기본키 또는 고유키를 참조하여 데이터 관계를 보장한다."}'::jsonb),
    (2403, 2101, 3, 'QA', '{"question":"고유키의 의미는 무엇인가요?","answer":"고유키는 중복 값을 제한한다.","content":"고유키 → 고유키는 중복 값을 제한한다."}'::jsonb),
    (2404, 2102, 1, 'QA', '{"question":"SELECT의 의미는 무엇인가요?","answer":"SELECT는 지정한 테이블에서 데이터를 조회한다.","content":"SELECT → SELECT는 지정한 테이블에서 데이터를 조회한다."}'::jsonb),
    (2405, 2102, 2, 'QA', '{"question":"WHERE의 의미는 무엇인가요?","answer":"WHERE는 조건을 만족하는 행을 선택한다.","content":"WHERE → WHERE는 조건을 만족하는 행을 선택한다."}'::jsonb),
    (2406, 2102, 3, 'QA', '{"question":"JOIN의 의미는 무엇인가요?","answer":"JOIN은 관계를 이용하여 여러 테이블의 데이터를 결합한다.","content":"JOIN → JOIN은 관계를 이용하여 여러 테이블의 데이터를 결합한다."}'::jsonb),
    (2407, 2103, 1, 'QA', '{"question":"트랜잭션의 의미는 무엇인가요?","answer":"트랜잭션은 관련 작업을 하나의 단위로 처리한다.","content":"트랜잭션 → 트랜잭션은 관련 작업을 하나의 단위로 처리한다."}'::jsonb),
    (2408, 2103, 2, 'QA', '{"question":"COMMIT의 의미는 무엇인가요?","answer":"COMMIT은 트랜잭션의 변경 결과를 확정한다.","content":"COMMIT → COMMIT은 트랜잭션의 변경 결과를 확정한다."}'::jsonb),
    (2409, 2103, 3, 'QA', '{"question":"ROLLBACK의 의미는 무엇인가요?","answer":"ROLLBACK은 아직 확정되지 않은 트랜잭션 변경을 취소한다.","content":"ROLLBACK → ROLLBACK은 아직 확정되지 않은 트랜잭션 변경을 취소한다."}'::jsonb);

INSERT INTO tbl_note_block_evidence (block_id, locator_id, evidence_excerpt) VALUES
    (2401, 2301, '기본키는 테이블의 각 행을 고유하게 식별하며 NULL을 허용하지 않는다.'),
    (2402, 2302, '외래키는 다른 테이블의 기본키 또는 고유키를 참조하여 데이터 관계를 보장한다.'),
    (2403, 2303, '고유키는 중복 값을 제한한다.'),
    (2404, 2304, 'SELECT는 지정한 테이블에서 데이터를 조회한다.'),
    (2405, 2305, 'WHERE는 조건을 만족하는 행을 선택한다.'),
    (2406, 2306, 'JOIN은 관계를 이용하여 여러 테이블의 데이터를 결합한다.'),
    (2407, 2307, '트랜잭션은 관련 작업을 하나의 단위로 처리한다.'),
    (2408, 2308, 'COMMIT은 트랜잭션의 변경 결과를 확정한다.'),
    (2409, 2309, 'ROLLBACK은 아직 확정되지 않은 트랜잭션 변경을 취소한다.');

INSERT INTO tbl_flashcard (card_id, subtopic_id, term, meaning, locator_id) VALUES
    (2501, 2101, '기본키', '기본키는 테이블의 각 행을 고유하게 식별하며 NULL을 허용하지 않는다.', 2301),
    (2502, 2101, '외래키', '외래키는 다른 테이블의 기본키 또는 고유키를 참조하여 데이터 관계를 보장한다.', 2302),
    (2503, 2101, '고유키', '고유키는 중복 값을 제한한다.', 2303),
    (2504, 2102, 'SELECT', 'SELECT는 지정한 테이블에서 데이터를 조회한다.', 2304),
    (2505, 2102, 'WHERE', 'WHERE는 조건을 만족하는 행을 선택한다.', 2305),
    (2506, 2102, 'JOIN', 'JOIN은 관계를 이용하여 여러 테이블의 데이터를 결합한다.', 2306),
    (2507, 2103, '트랜잭션', '트랜잭션은 관련 작업을 하나의 단위로 처리한다.', 2307),
    (2508, 2103, 'COMMIT', 'COMMIT은 트랜잭션의 변경 결과를 확정한다.', 2308),
    (2509, 2103, 'ROLLBACK', 'ROLLBACK은 아직 확정되지 않은 트랜잭션 변경을 취소한다.', 2309);

INSERT INTO tbl_question (question_id, subtopic_id, concept_keys, question_kind, subjective_kind, prompt, truth_answer, model_answer, grading_criteria, keywords, hint_block_id) VALUES
    (2601, 2101, ARRAY['source:2001:PK'], 'TIMED_OX', NULL, '기본키는 행을 고유하게 식별한다', TRUE, NULL, NULL, NULL, 2401),
    (2602, 2101, ARRAY['source:2001:PK'], 'MULTIPLE_CHOICE', NULL, '기본키에 대한 올바른 설명은?', NULL, NULL, NULL, NULL, 2401),
    (2603, 2101, ARRAY['source:2001:PK'], 'WRITTEN_ANSWER', 'DEFINITION', '기본키의 핵심 역할을 한 문장으로 설명하세요.', NULL, '기본키는 테이블의 각 행을 고유하게 식별하며 NULL을 허용하지 않는다.', '기본키의 역할을 원문과 일치하게 설명', ARRAY['기본키'], 2401),
    (2604, 2101, ARRAY['source:2001:FK'], 'TIMED_OX', NULL, '외래키는 참조 대상이 없어도 항상 유효하다', FALSE, NULL, NULL, NULL, 2402),
    (2605, 2101, ARRAY['source:2001:FK'], 'MULTIPLE_CHOICE', NULL, '외래키에 대한 올바른 설명은?', NULL, NULL, NULL, NULL, 2402),
    (2606, 2101, ARRAY['source:2001:FK'], 'WRITTEN_ANSWER', 'APPLICATION', '외래키의 핵심 역할을 한 문장으로 설명하세요.', NULL, '외래키는 다른 테이블의 기본키 또는 고유키를 참조하여 데이터 관계를 보장한다.', '외래키의 역할을 원문과 일치하게 설명', ARRAY['외래키'], 2402),
    (2607, 2101, ARRAY['source:2001:UQ'], 'TIMED_OX', NULL, '고유키는 중복 값을 제한한다', TRUE, NULL, NULL, NULL, 2403),
    (2608, 2101, ARRAY['source:2001:UQ'], 'MULTIPLE_CHOICE', NULL, '고유키에 대한 올바른 설명은?', NULL, NULL, NULL, NULL, 2403),
    (2609, 2101, ARRAY['source:2001:UQ'], 'WRITTEN_ANSWER', 'COMPARISON', '고유키의 핵심 역할을 한 문장으로 설명하세요.', NULL, '고유키는 중복 값을 제한한다.', '고유키의 역할을 원문과 일치하게 설명', ARRAY['고유키'], 2403),
    (2610, 2102, ARRAY['source:2001:SELECT'], 'TIMED_OX', NULL, 'SELECT는 데이터를 조회한다', TRUE, NULL, NULL, NULL, 2404),
    (2611, 2102, ARRAY['source:2001:SELECT'], 'MULTIPLE_CHOICE', NULL, 'SELECT에 대한 올바른 설명은?', NULL, NULL, NULL, NULL, 2404),
    (2612, 2102, ARRAY['source:2001:SELECT'], 'WRITTEN_ANSWER', 'DEFINITION', 'SELECT의 핵심 역할을 한 문장으로 설명하세요.', NULL, 'SELECT는 지정한 테이블에서 데이터를 조회한다.', 'SELECT의 역할을 원문과 일치하게 설명', ARRAY['SELECT'], 2404),
    (2613, 2102, ARRAY['source:2001:WHERE'], 'TIMED_OX', NULL, 'WHERE는 테이블 구조만 변경한다', FALSE, NULL, NULL, NULL, 2405),
    (2614, 2102, ARRAY['source:2001:WHERE'], 'MULTIPLE_CHOICE', NULL, 'WHERE에 대한 올바른 설명은?', NULL, NULL, NULL, NULL, 2405),
    (2615, 2102, ARRAY['source:2001:WHERE'], 'WRITTEN_ANSWER', 'APPLICATION', 'WHERE의 핵심 역할을 한 문장으로 설명하세요.', NULL, 'WHERE는 조건을 만족하는 행을 선택한다.', 'WHERE의 역할을 원문과 일치하게 설명', ARRAY['WHERE'], 2405),
    (2616, 2102, ARRAY['source:2001:JOIN'], 'TIMED_OX', NULL, 'JOIN은 테이블 데이터를 결합한다', TRUE, NULL, NULL, NULL, 2406),
    (2617, 2102, ARRAY['source:2001:JOIN'], 'MULTIPLE_CHOICE', NULL, 'JOIN에 대한 올바른 설명은?', NULL, NULL, NULL, NULL, 2406),
    (2618, 2102, ARRAY['source:2001:JOIN'], 'WRITTEN_ANSWER', 'COMPARISON', 'JOIN의 핵심 역할을 한 문장으로 설명하세요.', NULL, 'JOIN은 관계를 이용하여 여러 테이블의 데이터를 결합한다.', 'JOIN의 역할을 원문과 일치하게 설명', ARRAY['JOIN'], 2406),
    (2619, 2103, ARRAY['source:2001:TRANSACTION'], 'TIMED_OX', NULL, '트랜잭션은 작업을 하나의 단위로 처리한다', TRUE, NULL, NULL, NULL, 2407),
    (2620, 2103, ARRAY['source:2001:TRANSACTION'], 'MULTIPLE_CHOICE', NULL, '트랜잭션에 대한 올바른 설명은?', NULL, NULL, NULL, NULL, 2407),
    (2621, 2103, ARRAY['source:2001:TRANSACTION'], 'WRITTEN_ANSWER', 'DEFINITION', '트랜잭션의 핵심 역할을 한 문장으로 설명하세요.', NULL, '트랜잭션은 관련 작업을 하나의 단위로 처리한다.', '트랜잭션의 역할을 원문과 일치하게 설명', ARRAY['트랜잭션'], 2407),
    (2622, 2103, ARRAY['source:2001:COMMIT'], 'TIMED_OX', NULL, 'COMMIT은 변경을 취소한다', FALSE, NULL, NULL, NULL, 2408),
    (2623, 2103, ARRAY['source:2001:COMMIT'], 'MULTIPLE_CHOICE', NULL, 'COMMIT에 대한 올바른 설명은?', NULL, NULL, NULL, NULL, 2408),
    (2624, 2103, ARRAY['source:2001:COMMIT'], 'WRITTEN_ANSWER', 'APPLICATION', 'COMMIT의 핵심 역할을 한 문장으로 설명하세요.', NULL, 'COMMIT은 트랜잭션의 변경 결과를 확정한다.', 'COMMIT의 역할을 원문과 일치하게 설명', ARRAY['COMMIT'], 2408),
    (2625, 2103, ARRAY['source:2001:ROLLBACK'], 'TIMED_OX', NULL, 'ROLLBACK은 확정되지 않은 변경을 취소한다', TRUE, NULL, NULL, NULL, 2409),
    (2626, 2103, ARRAY['source:2001:ROLLBACK'], 'MULTIPLE_CHOICE', NULL, 'ROLLBACK에 대한 올바른 설명은?', NULL, NULL, NULL, NULL, 2409),
    (2627, 2103, ARRAY['source:2001:ROLLBACK'], 'WRITTEN_ANSWER', 'COMPARISON', 'ROLLBACK의 핵심 역할을 한 문장으로 설명하세요.', NULL, 'ROLLBACK은 아직 확정되지 않은 트랜잭션 변경을 취소한다.', 'ROLLBACK의 역할을 원문과 일치하게 설명', ARRAY['ROLLBACK'], 2409);

INSERT INTO tbl_question_option (option_id, question_id, option_no, option_text, is_correct) VALUES
    (2701, 2602, 1, '기본키는 테이블의 각 행을 고유하게 식별하며 NULL을 허용하지 않는다.', TRUE),
    (2702, 2602, 2, '테이블의 모든 행을 삭제한다.', FALSE),
    (2703, 2602, 3, '항상 변경을 취소하고 확정한다.', FALSE),
    (2704, 2602, 4, '관계형 DB에서는 사용할 수 없다.', FALSE),
    (2705, 2605, 1, '외래키는 다른 테이블의 기본키 또는 고유키를 참조하여 데이터 관계를 보장한다.', TRUE),
    (2706, 2605, 2, '테이블의 모든 행을 삭제한다.', FALSE),
    (2707, 2605, 3, '항상 변경을 취소하고 확정한다.', FALSE),
    (2708, 2605, 4, '관계형 DB에서는 사용할 수 없다.', FALSE),
    (2709, 2608, 1, '고유키는 중복 값을 제한한다.', TRUE),
    (2710, 2608, 2, '테이블의 모든 행을 삭제한다.', FALSE),
    (2711, 2608, 3, '항상 변경을 취소하고 확정한다.', FALSE),
    (2712, 2608, 4, '관계형 DB에서는 사용할 수 없다.', FALSE),
    (2713, 2611, 1, 'SELECT는 지정한 테이블에서 데이터를 조회한다.', TRUE),
    (2714, 2611, 2, '테이블의 모든 행을 삭제한다.', FALSE),
    (2715, 2611, 3, '항상 변경을 취소하고 확정한다.', FALSE),
    (2716, 2611, 4, '관계형 DB에서는 사용할 수 없다.', FALSE),
    (2717, 2614, 1, 'WHERE는 조건을 만족하는 행을 선택한다.', TRUE),
    (2718, 2614, 2, '테이블의 모든 행을 삭제한다.', FALSE),
    (2719, 2614, 3, '항상 변경을 취소하고 확정한다.', FALSE),
    (2720, 2614, 4, '관계형 DB에서는 사용할 수 없다.', FALSE),
    (2721, 2617, 1, 'JOIN은 관계를 이용하여 여러 테이블의 데이터를 결합한다.', TRUE),
    (2722, 2617, 2, '테이블의 모든 행을 삭제한다.', FALSE),
    (2723, 2617, 3, '항상 변경을 취소하고 확정한다.', FALSE),
    (2724, 2617, 4, '관계형 DB에서는 사용할 수 없다.', FALSE),
    (2725, 2620, 1, '트랜잭션은 관련 작업을 하나의 단위로 처리한다.', TRUE),
    (2726, 2620, 2, '테이블의 모든 행을 삭제한다.', FALSE),
    (2727, 2620, 3, '항상 변경을 취소하고 확정한다.', FALSE),
    (2728, 2620, 4, '관계형 DB에서는 사용할 수 없다.', FALSE),
    (2729, 2623, 1, 'COMMIT은 트랜잭션의 변경 결과를 확정한다.', TRUE),
    (2730, 2623, 2, '테이블의 모든 행을 삭제한다.', FALSE),
    (2731, 2623, 3, '항상 변경을 취소하고 확정한다.', FALSE),
    (2732, 2623, 4, '관계형 DB에서는 사용할 수 없다.', FALSE),
    (2733, 2626, 1, 'ROLLBACK은 아직 확정되지 않은 트랜잭션 변경을 취소한다.', TRUE),
    (2734, 2626, 2, '테이블의 모든 행을 삭제한다.', FALSE),
    (2735, 2626, 3, '항상 변경을 취소하고 확정한다.', FALSE),
    (2736, 2626, 4, '관계형 DB에서는 사용할 수 없다.', FALSE);

INSERT INTO tbl_question_evidence (question_id, locator_id) VALUES
    (2601, 2301),
    (2602, 2301),
    (2603, 2301),
    (2604, 2302),
    (2605, 2302),
    (2606, 2302),
    (2607, 2303),
    (2608, 2303),
    (2609, 2303),
    (2610, 2304),
    (2611, 2304),
    (2612, 2304),
    (2613, 2305),
    (2614, 2305),
    (2615, 2305),
    (2616, 2306),
    (2617, 2306),
    (2618, 2306),
    (2619, 2307),
    (2620, 2307),
    (2621, 2307),
    (2622, 2308),
    (2623, 2308),
    (2624, 2308),
    (2625, 2309),
    (2626, 2309),
    (2627, 2309);

INSERT INTO tbl_member_material (material_id, member_id, source_id, material_name, removed_at) VALUES
    (3002, 1002, 2001, 'db-basics.txt', NULL),
    (3003, 1003, 2001, 'db-basics.txt', NULL),
    (3004, 1004, 2001, 'db-basics.txt', NULL),
    (3005, 1005, 2001, 'db-basics.txt', NULL),
    (3006, 1006, 2003, 'db-retry.txt', NULL),
    (3007, 1007, 2001, 'db-basics.txt', NULL),
    (3008, 1008, 2001, 'db-basics.txt', NULL),
    (3009, 1009, 2001, 'db-basics.txt', NULL),
    (3010, 1010, 2001, 'db-basics.txt', NULL),
    (3011, 1011, 2001, 'db-basics.txt', CURRENT_TIMESTAMP - interval '1 day'),
    (3012, 1012, 2001, 'db-basics.txt', NULL),
    (3013, 1013, 2004, 'db-processing.txt', NULL);

INSERT INTO tbl_subject_progress (progress_id, material_id, current_subtopic_id, completed_at) VALUES
    (4002, 3002, 2101, NULL),
    (4003, 3003, 2101, NULL),
    (4004, 3004, 2101, NULL),
    (4005, 3005, 2101, NULL),
    (4007, 3007, 2103, CURRENT_TIMESTAMP - interval '1 day'),
    (4008, 3008, 2101, NULL),
    (4009, 3009, 2101, NULL),
    (4010, 3010, 2101, NULL),
    (4011, 3011, 2101, NULL),
    (4012, 3012, 2101, NULL);

INSERT INTO tbl_chapter_unlock (progress_id, subtopic_id, unlocked_at, flashcard_reward_granted) VALUES
    (4002, 2101, CURRENT_TIMESTAMP - interval '1 day', TRUE),
    (4003, 2101, CURRENT_TIMESTAMP - interval '1 day', FALSE),
    (4004, 2101, CURRENT_TIMESTAMP - interval '1 day', FALSE),
    (4004, 2102, CURRENT_TIMESTAMP - interval '1 day', FALSE),
    (4004, 2103, CURRENT_TIMESTAMP - interval '1 day', FALSE),
    (4005, 2101, CURRENT_TIMESTAMP - interval '1 day', FALSE),
    (4005, 2102, CURRENT_TIMESTAMP - interval '1 day', FALSE),
    (4005, 2103, CURRENT_TIMESTAMP - interval '1 day', FALSE),
    (4007, 2101, CURRENT_TIMESTAMP - interval '1 day', FALSE),
    (4007, 2102, CURRENT_TIMESTAMP - interval '1 day', FALSE),
    (4007, 2103, CURRENT_TIMESTAMP - interval '1 day', FALSE),
    (4008, 2101, CURRENT_TIMESTAMP - interval '1 day', FALSE),
    (4008, 2102, CURRENT_TIMESTAMP - interval '1 day', FALSE),
    (4008, 2103, CURRENT_TIMESTAMP - interval '1 day', FALSE),
    (4009, 2101, CURRENT_TIMESTAMP - interval '1 day', FALSE),
    (4009, 2102, CURRENT_TIMESTAMP - interval '1 day', FALSE),
    (4009, 2103, CURRENT_TIMESTAMP - interval '1 day', FALSE),
    (4010, 2101, CURRENT_TIMESTAMP - interval '1 day', FALSE),
    (4010, 2102, CURRENT_TIMESTAMP - interval '1 day', FALSE),
    (4010, 2103, CURRENT_TIMESTAMP - interval '1 day', FALSE),
    (4011, 2101, CURRENT_TIMESTAMP - interval '1 day', FALSE),
    (4012, 2101, CURRENT_TIMESTAMP - interval '1 day', FALSE);

INSERT INTO tbl_daughter (daughter_id, member_id, daughter_name, birth_month, birth_day, lifecycle_state, current_game_year, current_game_month, began_at, affection, stress, knowledge, logic, agility, sensitivity) VALUES
    (2002, 1002, '별이', 3, 15, 'RAISING', 1, 2, CURRENT_TIMESTAMP - interval '1 day', 50, 0, 2, 1, 1, 0),
    (2003, 1003, '별이', 3, 15, 'RAISING', 1, 1, CURRENT_TIMESTAMP - interval '1 day', 50, 0, 0, 0, 0, 0),
    (2004, 1004, '별이', 3, 15, 'RAISING', 1, 10, CURRENT_TIMESTAMP - interval '1 day', 55, 20, 5, 5, 5, 3),
    (2005, 1005, '별이', 3, 15, 'RUNAWAY', 1, 10, CURRENT_TIMESTAMP - interval '1 day', 40, 200, 0, 0, 1, 0),
    (2006, 1006, '별이', 3, 15, 'RAISING', 1, 1, CURRENT_TIMESTAMP - interval '1 day', 50, 0, 0, 0, 0, 0),
    (2007, 1007, '별이', 3, 15, 'RAISING', 1, 4, CURRENT_TIMESTAMP - interval '1 day', 52, 10, 5, 3, 2, 1),
    (2008, 1008, '별이', 3, 15, 'RAISING', 1, 10, CURRENT_TIMESTAMP - interval '1 day', 55, 20, 5, 5, 5, 3),
    (2009, 1009, '별이', 3, 15, 'RAISING', 1, 10, CURRENT_TIMESTAMP - interval '1 day', 55, 20, 5, 5, 5, 3),
    (2010, 1010, '별이', 3, 15, 'RAISING', 1, 10, CURRENT_TIMESTAMP - interval '1 day', 55, 20, 5, 5, 5, 3),
    (2012, 1012, '별이', 3, 15, 'RAISING', 1, 1, CURRENT_TIMESTAMP - interval '1 day', 50, 0, 0, 0, 0, 0),
    (2013, 1013, '별이', 3, 15, 'RAISING', 1, 1, CURRENT_TIMESTAMP - interval '1 day', 50, 0, 0, 0, 0, 0);

INSERT INTO tbl_emotion_assessment (emotion_assessment_id, daughter_id, emotion_code, assessed_at) VALUES
    (6002, 2002, 'NEUTRAL', CURRENT_TIMESTAMP - interval '1 day'),
    (6003, 2003, 'NEUTRAL', CURRENT_TIMESTAMP - interval '1 day'),
    (6004, 2004, 'NEUTRAL', CURRENT_TIMESTAMP - interval '1 day'),
    (6005, 2005, 'DEPRESSED', CURRENT_TIMESTAMP - interval '1 day'),
    (6006, 2006, 'NEUTRAL', CURRENT_TIMESTAMP - interval '1 day'),
    (6007, 2007, 'NEUTRAL', CURRENT_TIMESTAMP - interval '1 day'),
    (6008, 2008, 'NEUTRAL', CURRENT_TIMESTAMP - interval '1 day'),
    (6009, 2009, 'NEUTRAL', CURRENT_TIMESTAMP - interval '1 day'),
    (6010, 2010, 'NEUTRAL', CURRENT_TIMESTAMP - interval '1 day'),
    (6012, 2012, 'NEUTRAL', CURRENT_TIMESTAMP - interval '1 day'),
    (6013, 2013, 'NEUTRAL', CURRENT_TIMESTAMP - interval '1 day');

INSERT INTO tbl_archived_note (archived_note_id, material_id, archived_at, archive_reason) VALUES
    (1, 3011, CURRENT_TIMESTAMP - interval '1 day', 'SUBJECT_DELETED');

INSERT INTO tbl_archived_note_chapter (archived_note_id, subtopic_id) VALUES
    (1, 2101);

INSERT INTO tbl_saved_flashcard (member_id, card_id, subject_label_at_save, saved_at) VALUES
    (1011, 2501, 'db-basics.txt', CURRENT_TIMESTAMP - interval '1 day');

INSERT INTO tbl_month_plan (month_plan_id, daughter_id, game_year, game_month, plan_state) VALUES
    (7101, 2002, 1, 1, 'COMPLETED'),
    (7102, 2002, 1, 2, 'IN_PROGRESS'),
    (7103, 2003, 1, 1, 'IN_PROGRESS'),
    (7104, 2005, 1, 8, 'COMPLETED'),
    (7105, 2005, 1, 9, 'SKIPPED'),
    (7106, 2005, 1, 10, 'SKIPPED'),
    (7107, 2004, 1, 10, 'IN_PROGRESS'),
    (7108, 2008, 1, 10, 'IN_PROGRESS'),
    (7109, 2009, 1, 10, 'IN_PROGRESS'),
    (7110, 2010, 1, 10, 'IN_PROGRESS'),
    (7111, 2006, 1, 1, 'PLANNING'),
    (7112, 2007, 1, 4, 'WAITING_FOR_SUBTOPIC'),
    (7113, 2013, 1, 1, 'PLANNING'),
    (7114, 2012, 1, 1, 'IN_PROGRESS');

INSERT INTO tbl_action_slot (slot_id, month_plan_id, slot_no, activity_type, progress_id, subtopic_id, status_code, initial_stress, start_emotion_id) VALUES
    (8101, 7101, 1, 'FLASHCARD', 4002, 2101, 'COMPLETED', 0, 6002),
    (8102, 7101, 2, 'MULTIPLE_CHOICE', 4002, 2101, 'COMPLETED', 0, 6002),
    (8103, 7101, 3, 'REST', NULL, NULL, 'COMPLETED', 10, 6002),
    (8104, 7102, 1, 'MULTIPLE_CHOICE', 4002, 2101, 'IN_PROGRESS', 0, 6002),
    (8105, 7102, 2, 'WRITTEN_ANSWER', 4002, NULL, 'NOT_STARTED', NULL, NULL),
    (8106, 7102, 3, 'REST', NULL, NULL, 'NOT_STARTED', NULL, NULL),
    (8107, 7103, 1, 'WRITTEN_ANSWER', 4003, 2101, 'IN_PROGRESS', 0, 6003),
    (8108, 7103, 2, 'REST', NULL, NULL, 'NOT_STARTED', NULL, NULL),
    (8109, 7103, 3, 'TIMED_OX', 4003, NULL, 'NOT_STARTED', NULL, NULL),
    (8110, 7104, 1, 'TIMED_OX', 4005, 2101, 'COMPLETED', 160, 6005),
    (8111, 7104, 2, 'REST', NULL, NULL, 'COMPLETED', 170, 6005),
    (8112, 7104, 3, 'REST', NULL, NULL, 'COMPLETED', 135, 6005),
    (8113, 7105, 1, 'TIMED_OX', 4005, 2101, 'IN_PROGRESS', 180, 6005),
    (8114, 7105, 2, 'REST', NULL, NULL, 'NOT_STARTED', NULL, NULL),
    (8115, 7105, 3, 'WRITTEN_ANSWER', 4005, NULL, 'NOT_STARTED', NULL, NULL),
    (8116, 7114, 1, 'TIMED_OX', 4012, 2101, 'IN_PROGRESS', 0, 6012),
    (8117, 7114, 2, 'REST', NULL, NULL, 'NOT_STARTED', NULL, NULL),
    (8118, 7114, 3, 'FLASHCARD', 4012, NULL, 'NOT_STARTED', NULL, NULL);

INSERT INTO tbl_action_result (slot_id, knowledge_delta, logic_delta, agility_delta, sensitivity_delta, stress_delta, affection_delta, perfect_bonus_awarded, applied_at, gold_earned) VALUES
    (8101, 1, 0, 0, 0, 0, 0, FALSE, CURRENT_TIMESTAMP - interval '1 hour', 0),
    (8102, 1, 1, 1, 0, 10, 0, FALSE, CURRENT_TIMESTAMP - interval '1 hour', 67),
    (8103, 0, 0, 0, 0, -10, 0, FALSE, CURRENT_TIMESTAMP - interval '1 hour', 0),
    (8110, 0, 0, 1, 0, 10, 0, FALSE, CURRENT_TIMESTAMP - interval '1 hour', 34),
    (8111, 0, 0, 0, 0, -35, 0, FALSE, CURRENT_TIMESTAMP - interval '1 hour', 0),
    (8112, 0, 0, 0, 0, -35, 0, FALSE, CURRENT_TIMESTAMP - interval '1 hour', 0);

INSERT INTO tbl_slot_flashcard (slot_id, card_id, display_no, choice_code, chosen_at) VALUES
    (8101, 2501, 1, 'SAVE', CURRENT_TIMESTAMP - interval '1 hour'),
    (8101, 2502, 2, 'PASS', CURRENT_TIMESTAMP - interval '1 hour'),
    (8101, 2503, 3, 'PASS', CURRENT_TIMESTAMP - interval '1 hour');

INSERT INTO tbl_saved_flashcard (member_id, card_id, subject_label_at_save, saved_at) VALUES
    (1002, 2501, 'db-basics.txt', CURRENT_TIMESTAMP - interval '1 hour');

INSERT INTO tbl_slot_question (slot_question_id, slot_id, original_question_id, question_no, prompt_at_issue, opened_at, selected_slot_option_id, truth_value, written_answer, answer_state, is_correct, stress_delta, answered_at, grading_basis) VALUES
    (9101, 8102, 2602, 1, '기본키에 대한 올바른 설명은?', CURRENT_TIMESTAMP - interval '1 hour', 10101, NULL, NULL, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '59 minutes 56 seconds', NULL),
    (9102, 8102, 2605, 2, '외래키에 대한 올바른 설명은?', CURRENT_TIMESTAMP - interval '1 hour', 10106, NULL, NULL, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '59 minutes 56 seconds', NULL),
    (9103, 8102, 2608, 3, '고유키에 대한 올바른 설명은?', CURRENT_TIMESTAMP - interval '1 hour', 10109, NULL, NULL, 'SUBMITTED', TRUE, -10, CURRENT_TIMESTAMP - interval '59 minutes 56 seconds', NULL),
    (9104, 8104, 2602, 1, '기본키에 대한 올바른 설명은?', CURRENT_TIMESTAMP - interval '1 hour', 10113, NULL, NULL, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '59 minutes 56 seconds', NULL),
    (9105, 8104, 2605, 2, '외래키에 대한 올바른 설명은?', CURRENT_TIMESTAMP - interval '1 hour', NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL),
    (9106, 8104, 2608, 3, '고유키에 대한 올바른 설명은?', NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL),
    (9107, 8107, 2603, 1, '기본키의 핵심 역할을 한 문장으로 설명하세요.', CURRENT_TIMESTAMP - interval '1 hour', NULL, NULL, '행을 고유하게 식별합니다.', 'RETRY_PENDING', NULL, NULL, NULL, jsonb_build_object('submissionRequestId', '00000000-0000-4000-8000-000000009107'::uuid, 'gradingSnapshot', '{"modelAnswer":"기본키는 테이블의 각 행을 고유하게 식별하며 NULL을 허용하지 않는다.","gradingCriteria":"기본키의 역할을 원문과 일치하게 설명","keywords":["기본키"],"subjectiveKind":"DEFINITION"}'::jsonb, 'basis', NULL)::text),
    (9108, 8110, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '1 hour', NULL, TRUE, NULL, 'SUBMITTED', TRUE, -5, CURRENT_TIMESTAMP - interval '59 minutes 56 seconds', NULL),
    (9109, 8110, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '1 hour', NULL, FALSE, NULL, 'SUBMITTED', TRUE, -5, CURRENT_TIMESTAMP - interval '59 minutes 56 seconds', NULL),
    (9110, 8110, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '1 hour', NULL, FALSE, NULL, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '59 minutes 56 seconds', NULL),
    (9111, 8113, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '1 hour', NULL, FALSE, NULL, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '59 minutes 56 seconds', NULL),
    (9112, 8113, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL),
    (9113, 8113, 2607, 3, '고유키는 중복 값을 제한한다', NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL),
    (9114, 8116, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '1 hour', NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL),
    (9115, 8116, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL),
    (9116, 8116, 2607, 3, '고유키는 중복 값을 제한한다', NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL);

INSERT INTO tbl_slot_option (slot_option_id, slot_question_id, display_no, option_text_at_issue, correct_at_issue) VALUES
    (10101, 9101, 1, '기본키는 테이블의 각 행을 고유하게 식별하며 NULL을 허용하지 않는다.', TRUE),
    (10102, 9101, 2, '테이블의 모든 행을 삭제한다.', FALSE),
    (10103, 9101, 3, '항상 변경을 취소하고 확정한다.', FALSE),
    (10104, 9101, 4, '관계형 DB에서는 사용할 수 없다.', FALSE),
    (10105, 9102, 1, '외래키는 다른 테이블의 기본키 또는 고유키를 참조하여 데이터 관계를 보장한다.', TRUE),
    (10106, 9102, 2, '테이블의 모든 행을 삭제한다.', FALSE),
    (10107, 9102, 3, '항상 변경을 취소하고 확정한다.', FALSE),
    (10108, 9102, 4, '관계형 DB에서는 사용할 수 없다.', FALSE),
    (10109, 9103, 1, '고유키는 중복 값을 제한한다.', TRUE),
    (10110, 9103, 2, '테이블의 모든 행을 삭제한다.', FALSE),
    (10111, 9103, 3, '항상 변경을 취소하고 확정한다.', FALSE),
    (10112, 9103, 4, '관계형 DB에서는 사용할 수 없다.', FALSE),
    (10113, 9104, 1, '기본키는 테이블의 각 행을 고유하게 식별하며 NULL을 허용하지 않는다.', TRUE),
    (10114, 9104, 2, '테이블의 모든 행을 삭제한다.', FALSE),
    (10115, 9104, 3, '항상 변경을 취소하고 확정한다.', FALSE),
    (10116, 9104, 4, '관계형 DB에서는 사용할 수 없다.', FALSE),
    (10117, 9105, 1, '외래키는 다른 테이블의 기본키 또는 고유키를 참조하여 데이터 관계를 보장한다.', TRUE),
    (10118, 9105, 2, '테이블의 모든 행을 삭제한다.', FALSE),
    (10119, 9105, 3, '항상 변경을 취소하고 확정한다.', FALSE),
    (10120, 9105, 4, '관계형 DB에서는 사용할 수 없다.', FALSE),
    (10121, 9106, 1, '고유키는 중복 값을 제한한다.', TRUE),
    (10122, 9106, 2, '테이블의 모든 행을 삭제한다.', FALSE),
    (10123, 9106, 3, '항상 변경을 취소하고 확정한다.', FALSE),
    (10124, 9106, 4, '관계형 DB에서는 사용할 수 없다.', FALSE);

INSERT INTO tbl_hint_usage (slot_question_id, used_at) VALUES
    (9101, CURRENT_TIMESTAMP - interval '1 hour'),
    (9105, CURRENT_TIMESTAMP);

INSERT INTO tbl_runaway (daughter_id, start_game_year, start_game_month, duration_months, triggered_at) VALUES
    (2005, 1, 9, 2, CURRENT_TIMESTAMP - interval '2 hours');

INSERT INTO tbl_chat (chat_id, daughter_id, emotion_assessment_id, topic_code, user_message, assistant_message, answer_state, chatted_at) VALUES
    (1, 2002, 6002, 'STUDY_QUESTION', '기본키는 뭐야?', '아빠, 기본키는 테이블의 각 행을 고유하게 식별해요.', 'SUCCEEDED', CURRENT_TIMESTAMP - interval '1 hour');

INSERT INTO tbl_rest_chat (chat_id, slot_id) VALUES
    (1, 8103);

INSERT INTO tbl_chat_evidence (chat_id, locator_id, evidence_excerpt) VALUES
    (1, 2301, '기본키는 테이블의 각 행을 고유하게 식별하며 NULL을 허용하지 않는다.');

-- 시험용 금화 잔액: 회원 1002 가입금 + 실제 완료된 퀴즈 보상 67G.
UPDATE tbl_member SET gold_balance=1067 WHERE member_id=1002;
-- 수확제 평가 범위를 재현하도록 실제 9월 학습 기록을 남깁니다.
INSERT INTO tbl_month_plan (month_plan_id, daughter_id, game_year, game_month, plan_state) VALUES
    (8204, 2004, 1, 9, 'COMPLETED');

INSERT INTO tbl_action_slot (slot_id, month_plan_id, slot_no, activity_type, progress_id, subtopic_id, status_code, initial_stress, start_emotion_id) VALUES
    (11040, 8204, 1, 'FLASHCARD', 4004, 2101, 'COMPLETED', 20, 6004);

INSERT INTO tbl_slot_flashcard (slot_id, card_id, display_no, choice_code, chosen_at) VALUES
    (11040, 2501, 1, 'PASS', CURRENT_TIMESTAMP - interval '2 hours'),
    (11040, 2502, 2, 'PASS', CURRENT_TIMESTAMP - interval '2 hours'),
    (11040, 2503, 3, 'PASS', CURRENT_TIMESTAMP - interval '2 hours');

INSERT INTO tbl_action_result (slot_id, knowledge_delta, applied_at) VALUES
    (11040, 1, CURRENT_TIMESTAMP - interval '2 hours');

INSERT INTO tbl_action_slot (slot_id, month_plan_id, slot_no, activity_type, progress_id, subtopic_id, status_code, initial_stress, start_emotion_id) VALUES
    (11041, 8204, 2, 'FLASHCARD', 4004, 2102, 'COMPLETED', 20, 6004);

INSERT INTO tbl_slot_flashcard (slot_id, card_id, display_no, choice_code, chosen_at) VALUES
    (11041, 2504, 1, 'PASS', CURRENT_TIMESTAMP - interval '2 hours'),
    (11041, 2505, 2, 'PASS', CURRENT_TIMESTAMP - interval '2 hours'),
    (11041, 2506, 3, 'PASS', CURRENT_TIMESTAMP - interval '2 hours');

INSERT INTO tbl_action_result (slot_id, knowledge_delta, applied_at) VALUES
    (11041, 1, CURRENT_TIMESTAMP - interval '2 hours');

INSERT INTO tbl_action_slot (slot_id, month_plan_id, slot_no, activity_type, progress_id, subtopic_id, status_code, initial_stress, start_emotion_id) VALUES
    (11042, 8204, 3, 'FLASHCARD', 4004, 2103, 'COMPLETED', 20, 6004);

INSERT INTO tbl_slot_flashcard (slot_id, card_id, display_no, choice_code, chosen_at) VALUES
    (11042, 2507, 1, 'PASS', CURRENT_TIMESTAMP - interval '2 hours'),
    (11042, 2508, 2, 'PASS', CURRENT_TIMESTAMP - interval '2 hours'),
    (11042, 2509, 3, 'PASS', CURRENT_TIMESTAMP - interval '2 hours');

INSERT INTO tbl_action_result (slot_id, knowledge_delta, applied_at) VALUES
    (11042, 1, CURRENT_TIMESTAMP - interval '2 hours');

UPDATE tbl_chapter_unlock SET flashcard_reward_granted=true WHERE progress_id=4004;
UPDATE tbl_subject_progress SET current_subtopic_id=2103 WHERE progress_id=4004;
INSERT INTO tbl_month_plan (month_plan_id, daughter_id, game_year, game_month, plan_state) VALUES
    (8208, 2008, 1, 9, 'COMPLETED');

INSERT INTO tbl_action_slot (slot_id, month_plan_id, slot_no, activity_type, progress_id, subtopic_id, status_code, initial_stress, start_emotion_id) VALUES
    (11080, 8208, 1, 'FLASHCARD', 4008, 2101, 'COMPLETED', 20, 6008);

INSERT INTO tbl_slot_flashcard (slot_id, card_id, display_no, choice_code, chosen_at) VALUES
    (11080, 2501, 1, 'PASS', CURRENT_TIMESTAMP - interval '2 hours'),
    (11080, 2502, 2, 'PASS', CURRENT_TIMESTAMP - interval '2 hours'),
    (11080, 2503, 3, 'PASS', CURRENT_TIMESTAMP - interval '2 hours');

INSERT INTO tbl_action_result (slot_id, knowledge_delta, applied_at) VALUES
    (11080, 1, CURRENT_TIMESTAMP - interval '2 hours');

INSERT INTO tbl_action_slot (slot_id, month_plan_id, slot_no, activity_type, progress_id, subtopic_id, status_code, initial_stress, start_emotion_id) VALUES
    (11081, 8208, 2, 'FLASHCARD', 4008, 2102, 'COMPLETED', 20, 6008);

INSERT INTO tbl_slot_flashcard (slot_id, card_id, display_no, choice_code, chosen_at) VALUES
    (11081, 2504, 1, 'PASS', CURRENT_TIMESTAMP - interval '2 hours'),
    (11081, 2505, 2, 'PASS', CURRENT_TIMESTAMP - interval '2 hours'),
    (11081, 2506, 3, 'PASS', CURRENT_TIMESTAMP - interval '2 hours');

INSERT INTO tbl_action_result (slot_id, knowledge_delta, applied_at) VALUES
    (11081, 1, CURRENT_TIMESTAMP - interval '2 hours');

INSERT INTO tbl_action_slot (slot_id, month_plan_id, slot_no, activity_type, progress_id, subtopic_id, status_code, initial_stress, start_emotion_id) VALUES
    (11082, 8208, 3, 'FLASHCARD', 4008, 2103, 'COMPLETED', 20, 6008);

INSERT INTO tbl_slot_flashcard (slot_id, card_id, display_no, choice_code, chosen_at) VALUES
    (11082, 2507, 1, 'PASS', CURRENT_TIMESTAMP - interval '2 hours'),
    (11082, 2508, 2, 'PASS', CURRENT_TIMESTAMP - interval '2 hours'),
    (11082, 2509, 3, 'PASS', CURRENT_TIMESTAMP - interval '2 hours');

INSERT INTO tbl_action_result (slot_id, knowledge_delta, applied_at) VALUES
    (11082, 1, CURRENT_TIMESTAMP - interval '2 hours');

UPDATE tbl_chapter_unlock SET flashcard_reward_granted=true WHERE progress_id=4008;
UPDATE tbl_subject_progress SET current_subtopic_id=2103 WHERE progress_id=4008;
INSERT INTO tbl_month_plan (month_plan_id, daughter_id, game_year, game_month, plan_state) VALUES
    (8209, 2009, 1, 9, 'COMPLETED');

INSERT INTO tbl_action_slot (slot_id, month_plan_id, slot_no, activity_type, progress_id, subtopic_id, status_code, initial_stress, start_emotion_id) VALUES
    (11090, 8209, 1, 'FLASHCARD', 4009, 2101, 'COMPLETED', 20, 6009);

INSERT INTO tbl_slot_flashcard (slot_id, card_id, display_no, choice_code, chosen_at) VALUES
    (11090, 2501, 1, 'PASS', CURRENT_TIMESTAMP - interval '2 hours'),
    (11090, 2502, 2, 'PASS', CURRENT_TIMESTAMP - interval '2 hours'),
    (11090, 2503, 3, 'PASS', CURRENT_TIMESTAMP - interval '2 hours');

INSERT INTO tbl_action_result (slot_id, knowledge_delta, applied_at) VALUES
    (11090, 1, CURRENT_TIMESTAMP - interval '2 hours');

INSERT INTO tbl_action_slot (slot_id, month_plan_id, slot_no, activity_type, progress_id, subtopic_id, status_code, initial_stress, start_emotion_id) VALUES
    (11091, 8209, 2, 'FLASHCARD', 4009, 2102, 'COMPLETED', 20, 6009);

INSERT INTO tbl_slot_flashcard (slot_id, card_id, display_no, choice_code, chosen_at) VALUES
    (11091, 2504, 1, 'PASS', CURRENT_TIMESTAMP - interval '2 hours'),
    (11091, 2505, 2, 'PASS', CURRENT_TIMESTAMP - interval '2 hours'),
    (11091, 2506, 3, 'PASS', CURRENT_TIMESTAMP - interval '2 hours');

INSERT INTO tbl_action_result (slot_id, knowledge_delta, applied_at) VALUES
    (11091, 1, CURRENT_TIMESTAMP - interval '2 hours');

INSERT INTO tbl_action_slot (slot_id, month_plan_id, slot_no, activity_type, progress_id, subtopic_id, status_code, initial_stress, start_emotion_id) VALUES
    (11092, 8209, 3, 'FLASHCARD', 4009, 2103, 'COMPLETED', 20, 6009);

INSERT INTO tbl_slot_flashcard (slot_id, card_id, display_no, choice_code, chosen_at) VALUES
    (11092, 2507, 1, 'PASS', CURRENT_TIMESTAMP - interval '2 hours'),
    (11092, 2508, 2, 'PASS', CURRENT_TIMESTAMP - interval '2 hours'),
    (11092, 2509, 3, 'PASS', CURRENT_TIMESTAMP - interval '2 hours');

INSERT INTO tbl_action_result (slot_id, knowledge_delta, applied_at) VALUES
    (11092, 1, CURRENT_TIMESTAMP - interval '2 hours');

UPDATE tbl_chapter_unlock SET flashcard_reward_granted=true WHERE progress_id=4009;
UPDATE tbl_subject_progress SET current_subtopic_id=2103 WHERE progress_id=4009;
INSERT INTO tbl_month_plan (month_plan_id, daughter_id, game_year, game_month, plan_state) VALUES
    (8210, 2010, 1, 9, 'COMPLETED');

INSERT INTO tbl_action_slot (slot_id, month_plan_id, slot_no, activity_type, progress_id, subtopic_id, status_code, initial_stress, start_emotion_id) VALUES
    (11100, 8210, 1, 'FLASHCARD', 4010, 2101, 'COMPLETED', 20, 6010);

INSERT INTO tbl_slot_flashcard (slot_id, card_id, display_no, choice_code, chosen_at) VALUES
    (11100, 2501, 1, 'PASS', CURRENT_TIMESTAMP - interval '2 hours'),
    (11100, 2502, 2, 'PASS', CURRENT_TIMESTAMP - interval '2 hours'),
    (11100, 2503, 3, 'PASS', CURRENT_TIMESTAMP - interval '2 hours');

INSERT INTO tbl_action_result (slot_id, knowledge_delta, applied_at) VALUES
    (11100, 1, CURRENT_TIMESTAMP - interval '2 hours');

INSERT INTO tbl_action_slot (slot_id, month_plan_id, slot_no, activity_type, progress_id, subtopic_id, status_code, initial_stress, start_emotion_id) VALUES
    (11101, 8210, 2, 'FLASHCARD', 4010, 2102, 'COMPLETED', 20, 6010);

INSERT INTO tbl_slot_flashcard (slot_id, card_id, display_no, choice_code, chosen_at) VALUES
    (11101, 2504, 1, 'PASS', CURRENT_TIMESTAMP - interval '2 hours'),
    (11101, 2505, 2, 'PASS', CURRENT_TIMESTAMP - interval '2 hours'),
    (11101, 2506, 3, 'PASS', CURRENT_TIMESTAMP - interval '2 hours');

INSERT INTO tbl_action_result (slot_id, knowledge_delta, applied_at) VALUES
    (11101, 1, CURRENT_TIMESTAMP - interval '2 hours');

INSERT INTO tbl_action_slot (slot_id, month_plan_id, slot_no, activity_type, progress_id, subtopic_id, status_code, initial_stress, start_emotion_id) VALUES
    (11102, 8210, 3, 'FLASHCARD', 4010, 2103, 'COMPLETED', 20, 6010);

INSERT INTO tbl_slot_flashcard (slot_id, card_id, display_no, choice_code, chosen_at) VALUES
    (11102, 2507, 1, 'PASS', CURRENT_TIMESTAMP - interval '2 hours'),
    (11102, 2508, 2, 'PASS', CURRENT_TIMESTAMP - interval '2 hours'),
    (11102, 2509, 3, 'PASS', CURRENT_TIMESTAMP - interval '2 hours');

INSERT INTO tbl_action_result (slot_id, knowledge_delta, applied_at) VALUES
    (11102, 1, CURRENT_TIMESTAMP - interval '2 hours');

UPDATE tbl_chapter_unlock SET flashcard_reward_granted=true WHERE progress_id=4010;
UPDATE tbl_subject_progress SET current_subtopic_id=2103 WHERE progress_id=4010;
INSERT INTO tbl_member (member_id, email, nickname, terms_agreed_at, privacy_agreed_at, free_hint_next_reset_at) VALUES
    (1014, 'festival_pending@example.test', 'festival_pending', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + interval '24 hours');

INSERT INTO tbl_member_auth(member_id,password_hash,login_provider) VALUES (1014,crypt('Usertest!123',gen_salt('bf',10)),'EMAIL');
INSERT INTO tbl_daughter (daughter_id, member_id, daughter_name, birth_month, birth_day, lifecycle_state, current_game_year, current_game_month) VALUES
    (2014, 1014, '별이', 3, 15, 'RAISING', 1, 10);

INSERT INTO tbl_emotion_assessment (emotion_assessment_id, daughter_id, emotion_code) VALUES
    (6014, 2014, 'NEUTRAL');

INSERT INTO tbl_member_material (material_id, member_id, source_id, material_name) VALUES
    (3014, 1014, 2001, 'db-basics.txt');

INSERT INTO tbl_subject_progress (progress_id, material_id, current_subtopic_id) VALUES
    (4014, 3014, 2101);

INSERT INTO tbl_month_plan (month_plan_id, daughter_id, game_year, game_month, plan_state) VALUES
    (9314, 2014, 1, 10, 'IN_PROGRESS');

INSERT INTO tbl_member (member_id, email, nickname, terms_agreed_at, privacy_agreed_at, free_hint_next_reset_at) VALUES
    (1015, 'festival_failed@example.test', 'festival_failed', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + interval '24 hours');

INSERT INTO tbl_member_auth(member_id,password_hash,login_provider) VALUES (1015,crypt('Usertest!123',gen_salt('bf',10)),'EMAIL');
INSERT INTO tbl_daughter (daughter_id, member_id, daughter_name, birth_month, birth_day, lifecycle_state, current_game_year, current_game_month) VALUES
    (2015, 1015, '별이', 3, 15, 'RAISING', 1, 10);

INSERT INTO tbl_emotion_assessment (emotion_assessment_id, daughter_id, emotion_code) VALUES
    (6015, 2015, 'NEUTRAL');

INSERT INTO tbl_member_material (material_id, member_id, source_id, material_name) VALUES
    (3015, 1015, 2001, 'db-basics.txt');

INSERT INTO tbl_subject_progress (progress_id, material_id, current_subtopic_id) VALUES
    (4015, 3015, 2101);

INSERT INTO tbl_month_plan (month_plan_id, daughter_id, game_year, game_month, plan_state) VALUES
    (9315, 2015, 1, 10, 'IN_PROGRESS');

INSERT INTO tbl_festival (festival_id, daughter_id, game_year, event_kind, festival_state, content_state, content_retry_count, content_failure_reason, content_failure_step) VALUES
    (15001, 2005, 1, NULL, 'RUNAWAY_ABSENT', NULL, 0, NULL, NULL),
    (15002, 2014, 1, NULL, 'PENDING', NULL, 0, NULL, NULL),
    (15003, 2015, 1, 'SPEED_BINGO', 'IN_PROGRESS', 'FAILED', 3, '테스트 수확제 생성 장애', 'GENERATION'),
    (15100, 2004, 1, 'SPEED_BINGO', 'IN_PROGRESS', 'COMPLETED', 0, NULL, NULL),
    (15101, 2008, 1, 'PINPOINT', 'IN_PROGRESS', 'COMPLETED', 0, NULL, NULL),
    (15102, 2009, 1, 'SPEED_BELL', 'IN_PROGRESS', 'COMPLETED', 0, NULL, NULL),
    (15103, 2010, 1, 'WORD_PUZZLE', 'IN_PROGRESS', 'COMPLETED', 0, NULL, NULL);

INSERT INTO tbl_festival_entrant (entrant_id, festival_id, opponent_id, seed_no) VALUES
    (16001, 15100, NULL, 1),
    (16002, 15100, 1, 2),
    (16003, 15100, 2, 3),
    (16004, 15100, 3, 4),
    (16005, 15100, 4, 5),
    (16006, 15100, 5, 6),
    (16007, 15100, 6, 7),
    (16008, 15100, 7, 8),
    (16009, 15101, NULL, 1),
    (16010, 15101, 1, 2),
    (16011, 15101, 2, 3),
    (16012, 15101, 3, 4),
    (16013, 15101, 4, 5),
    (16014, 15101, 5, 6),
    (16015, 15101, 6, 7),
    (16016, 15101, 7, 8),
    (16017, 15102, NULL, 1),
    (16018, 15102, 1, 2),
    (16019, 15102, 2, 3),
    (16020, 15102, 3, 4),
    (16021, 15102, 4, 5),
    (16022, 15102, 5, 6),
    (16023, 15102, 6, 7),
    (16024, 15102, 7, 8),
    (16025, 15103, NULL, 1),
    (16026, 15103, 1, 2),
    (16027, 15103, 2, 3),
    (16028, 15103, 3, 4),
    (16029, 15103, 4, 5),
    (16030, 15103, 5, 6),
    (16031, 15103, 6, 7),
    (16032, 15103, 7, 8),
    (16033, 15003, NULL, 1),
    (16034, 15003, 1, 2),
    (16035, 15003, 2, 3),
    (16036, 15003, 3, 4),
    (16037, 15003, 4, 5),
    (16038, 15003, 5, 6),
    (16039, 15003, 6, 7),
    (16040, 15003, 7, 8);

INSERT INTO tbl_festival_match (match_id, festival_id, bracket_round, position_no, match_state) VALUES
    (17001, 15100, 'QUARTERFINAL', 1, 'IN_PROGRESS'),
    (17002, 15100, 'QUARTERFINAL', 2, 'COMPLETED'),
    (17003, 15100, 'QUARTERFINAL', 3, 'COMPLETED'),
    (17004, 15100, 'QUARTERFINAL', 4, 'COMPLETED'),
    (17005, 15101, 'QUARTERFINAL', 1, 'IN_PROGRESS'),
    (17006, 15101, 'QUARTERFINAL', 2, 'COMPLETED'),
    (17007, 15101, 'QUARTERFINAL', 3, 'COMPLETED'),
    (17008, 15101, 'QUARTERFINAL', 4, 'COMPLETED'),
    (17009, 15102, 'QUARTERFINAL', 1, 'IN_PROGRESS'),
    (17010, 15102, 'QUARTERFINAL', 2, 'COMPLETED'),
    (17011, 15102, 'QUARTERFINAL', 3, 'COMPLETED'),
    (17012, 15102, 'QUARTERFINAL', 4, 'COMPLETED'),
    (17013, 15103, 'QUARTERFINAL', 1, 'IN_PROGRESS'),
    (17014, 15103, 'QUARTERFINAL', 2, 'COMPLETED'),
    (17015, 15103, 'QUARTERFINAL', 3, 'COMPLETED'),
    (17016, 15103, 'QUARTERFINAL', 4, 'COMPLETED'),
    (17017, 15003, 'QUARTERFINAL', 1, 'IN_PROGRESS'),
    (17018, 15003, 'QUARTERFINAL', 2, 'COMPLETED'),
    (17019, 15003, 'QUARTERFINAL', 3, 'COMPLETED'),
    (17020, 15003, 'QUARTERFINAL', 4, 'COMPLETED');

INSERT INTO tbl_festival_match_side (match_id, entrant_id, side_no, final_score, side_result) VALUES
    (17001, 16001, 1, NULL, NULL),
    (17001, 16002, 2, NULL, NULL),
    (17002, 16003, 1, NULL, 'WIN'),
    (17002, 16004, 2, NULL, 'LOSE'),
    (17003, 16005, 1, NULL, 'WIN'),
    (17003, 16006, 2, NULL, 'LOSE'),
    (17004, 16007, 1, NULL, 'WIN'),
    (17004, 16008, 2, NULL, 'LOSE'),
    (17005, 16009, 1, NULL, NULL),
    (17005, 16010, 2, NULL, NULL),
    (17006, 16011, 1, NULL, 'WIN'),
    (17006, 16012, 2, NULL, 'LOSE'),
    (17007, 16013, 1, NULL, 'WIN'),
    (17007, 16014, 2, NULL, 'LOSE'),
    (17008, 16015, 1, NULL, 'WIN'),
    (17008, 16016, 2, NULL, 'LOSE'),
    (17009, 16017, 1, NULL, NULL),
    (17009, 16018, 2, NULL, NULL),
    (17010, 16019, 1, NULL, 'WIN'),
    (17010, 16020, 2, NULL, 'LOSE'),
    (17011, 16021, 1, NULL, 'WIN'),
    (17011, 16022, 2, NULL, 'LOSE'),
    (17012, 16023, 1, NULL, 'WIN'),
    (17012, 16024, 2, NULL, 'LOSE'),
    (17013, 16025, 1, NULL, NULL),
    (17013, 16026, 2, NULL, NULL),
    (17014, 16027, 1, NULL, 'WIN'),
    (17014, 16028, 2, NULL, 'LOSE'),
    (17015, 16029, 1, NULL, 'WIN'),
    (17015, 16030, 2, NULL, 'LOSE'),
    (17016, 16031, 1, NULL, 'WIN'),
    (17016, 16032, 2, NULL, 'LOSE'),
    (17017, 16033, 1, NULL, NULL),
    (17017, 16034, 2, NULL, NULL),
    (17018, 16035, 1, NULL, 'WIN'),
    (17018, 16036, 2, NULL, 'LOSE'),
    (17019, 16037, 1, NULL, 'WIN'),
    (17019, 16038, 2, NULL, 'LOSE'),
    (17020, 16039, 1, NULL, 'WIN'),
    (17020, 16040, 2, NULL, 'LOSE');

INSERT INTO tbl_festival_question (festival_question_id, match_id, subtopic_id, base_question_id, question_no, prompt, explanation, opened_at) VALUES
    (18001, 17001, 2101, NULL, 1, '행을 고유하게 식별하는 키', NULL, CURRENT_TIMESTAMP - interval '10 seconds'),
    (18002, 17001, 2101, NULL, 2, '다른 테이블의 키를 참조하는 키', NULL, NULL),
    (18003, 17001, 2101, NULL, 3, '중복을 제한하는 키', NULL, NULL),
    (18004, 17001, 2102, NULL, 4, '데이터를 조회하는 SQL 명령', NULL, NULL),
    (18005, 17001, 2102, NULL, 5, '조건에 맞는 행을 선택하는 절', NULL, NULL),
    (18006, 17001, 2102, NULL, 6, '테이블의 데이터를 결합하는 연산', NULL, NULL),
    (18007, 17001, 2103, NULL, 7, '관련 작업을 하나의 단위로 처리', NULL, NULL),
    (18008, 17001, 2103, NULL, 8, '변경을 확정하는 명령', NULL, NULL),
    (18009, 17001, 2103, NULL, 9, '확정되지 않은 변경을 취소하는 명령', NULL, NULL),
    (18010, 17005, 2101, NULL, 1, '잘못된 주장과 반박 근거를 고르세요.', '기본키는 NULL을 허용하지 않는다.', NULL),
    (18011, 17005, 2102, NULL, 2, '잘못된 주장과 반박 근거를 고르세요.', 'WHERE는 조건을 만족하는 행을 선택한다.', NULL),
    (18012, 17005, 2103, NULL, 3, '잘못된 주장과 반박 근거를 고르세요.', '트랜잭션은 작업을 하나의 단위로 처리한다.', NULL),
    (18013, 17009, 2101, NULL, 1, NULL, NULL, NULL),
    (18014, 17009, 2101, NULL, 2, NULL, NULL, NULL),
    (18015, 17009, 2101, NULL, 3, NULL, NULL, NULL),
    (18016, 17009, 2102, NULL, 4, NULL, NULL, NULL),
    (18017, 17009, 2102, NULL, 5, NULL, NULL, NULL),
    (18018, 17009, 2102, NULL, 6, NULL, NULL, NULL),
    (18019, 17009, 2103, NULL, 7, NULL, NULL, NULL),
    (18020, 17009, 2103, NULL, 8, NULL, NULL, NULL),
    (18021, 17009, 2103, NULL, 9, NULL, NULL, NULL),
    (18022, 17009, 2101, NULL, 10, NULL, NULL, NULL),
    (18023, 17013, 2101, NULL, 1, '기본키는 [ ___ ]처럼 각 행을 [ ___ ]하는 역할이다.', NULL, NULL),
    (18024, 17013, 2102, NULL, 2, 'WHERE는 [ ___ ]처럼 조건으로 행을 [ ___ ]한다.', NULL, NULL),
    (18025, 17013, 2103, NULL, 3, '트랜잭션은 [ ___ ]처럼 관련 작업을 하나로 [ ___ ]한다.', NULL, NULL);

INSERT INTO tbl_festival_question_evidence (festival_question_id, locator_id) VALUES
    (18001, 2301),
    (18002, 2302),
    (18003, 2303),
    (18004, 2304),
    (18005, 2305),
    (18006, 2306),
    (18007, 2307),
    (18008, 2308),
    (18009, 2309),
    (18010, 2301),
    (18011, 2305),
    (18012, 2307),
    (18013, 2301),
    (18014, 2302),
    (18015, 2303),
    (18016, 2304),
    (18017, 2305),
    (18018, 2306),
    (18019, 2307),
    (18020, 2308),
    (18021, 2309),
    (18022, 2301),
    (18023, 2301),
    (18024, 2304),
    (18025, 2307);

INSERT INTO tbl_festival_part (part_id, shared_match_id, festival_question_id, part_kind, part_no, display_text) VALUES
    (19001, 17001, NULL, 'BINGO_CELL', 1, '기본키'),
    (19002, 17001, NULL, 'BINGO_CELL', 2, '외래키'),
    (19003, 17001, NULL, 'BINGO_CELL', 3, '고유키'),
    (19004, 17001, NULL, 'BINGO_CELL', 4, 'SELECT'),
    (19005, 17001, NULL, 'BINGO_CELL', 5, 'WHERE'),
    (19006, 17001, NULL, 'BINGO_CELL', 6, 'JOIN'),
    (19007, 17001, NULL, 'BINGO_CELL', 7, '트랜잭션'),
    (19008, 17001, NULL, 'BINGO_CELL', 8, 'COMMIT'),
    (19009, 17001, NULL, 'BINGO_CELL', 9, 'ROLLBACK'),
    (19010, NULL, 18010, 'CLAIM', 1, '기본키는 행을 고유하게 식별한다.'),
    (19011, NULL, 18010, 'CLAIM', 2, '기본키는 NULL이 가능하다.'),
    (19012, NULL, 18010, 'CLAIM', 3, '외래키는 다른 테이블의 키를 참조한다.'),
    (19013, NULL, 18010, 'EVIDENCE', 1, '기본키는 NULL을 허용하지 않는다.'),
    (19014, NULL, 18010, 'EVIDENCE', 2, '자료와 무관한 주장이다.'),
    (19015, NULL, 18010, 'EVIDENCE', 3, '항상 모든 데이터를 삭제한다.'),
    (19016, NULL, 18011, 'CLAIM', 1, 'SELECT는 데이터를 조회한다.'),
    (19017, NULL, 18011, 'CLAIM', 2, 'WHERE는 테이블 구조를 바꾼다.'),
    (19018, NULL, 18011, 'CLAIM', 3, 'JOIN은 데이터를 결합한다.'),
    (19019, NULL, 18011, 'EVIDENCE', 1, 'WHERE는 조건을 만족하는 행을 선택한다.'),
    (19020, NULL, 18011, 'EVIDENCE', 2, '자료와 무관한 주장이다.'),
    (19021, NULL, 18011, 'EVIDENCE', 3, '항상 모든 데이터를 삭제한다.'),
    (19022, NULL, 18012, 'CLAIM', 1, 'COMMIT은 변경을 확정한다.'),
    (19023, NULL, 18012, 'CLAIM', 2, 'ROLLBACK은 확정되지 않은 변경을 취소한다.'),
    (19024, NULL, 18012, 'CLAIM', 3, '트랜잭션은 언제나 자동 커밋된다.'),
    (19025, NULL, 18012, 'EVIDENCE', 1, '트랜잭션은 작업을 하나의 단위로 처리한다.'),
    (19026, NULL, 18012, 'EVIDENCE', 2, '자료와 무관한 주장이다.'),
    (19027, NULL, 18012, 'EVIDENCE', 3, '항상 모든 데이터를 삭제한다.'),
    (19028, NULL, 18013, 'QUESTION_CARD', 1, '행의 고유 식별'),
    (19029, NULL, 18013, 'ANSWER_CARD', 1, '기본키'),
    (19030, NULL, 18014, 'QUESTION_CARD', 1, '다른 테이블 참조'),
    (19031, NULL, 18014, 'ANSWER_CARD', 1, '고유키'),
    (19032, NULL, 18015, 'QUESTION_CARD', 1, '중복 제한'),
    (19033, NULL, 18015, 'ANSWER_CARD', 1, '고유키'),
    (19034, NULL, 18016, 'QUESTION_CARD', 1, '데이터 조회'),
    (19035, NULL, 18016, 'ANSWER_CARD', 1, 'WHERE'),
    (19036, NULL, 18017, 'QUESTION_CARD', 1, '조건 선택'),
    (19037, NULL, 18017, 'ANSWER_CARD', 1, 'WHERE'),
    (19038, NULL, 18018, 'QUESTION_CARD', 1, '테이블 결합'),
    (19039, NULL, 18018, 'ANSWER_CARD', 1, '트랜잭션'),
    (19040, NULL, 18019, 'QUESTION_CARD', 1, '작업 단위'),
    (19041, NULL, 18019, 'ANSWER_CARD', 1, '트랜잭션'),
    (19042, NULL, 18020, 'QUESTION_CARD', 1, '변경 확정'),
    (19043, NULL, 18020, 'ANSWER_CARD', 1, 'ROLLBACK'),
    (19044, NULL, 18021, 'QUESTION_CARD', 1, '변경 취소'),
    (19045, NULL, 18021, 'ANSWER_CARD', 1, 'ROLLBACK'),
    (19046, NULL, 18022, 'QUESTION_CARD', 1, '행의 고유 식별'),
    (19047, NULL, 18022, 'ANSWER_CARD', 1, '외래키'),
    (19048, NULL, 18023, 'WORD_CHIP', 1, '이름표'),
    (19049, NULL, 18023, 'WORD_CHIP', 2, '식별'),
    (19050, NULL, 18023, 'WORD_CHIP', 3, '삭제'),
    (19051, NULL, 18023, 'WORD_CHIP', 4, '잠금'),
    (19052, NULL, 18024, 'WORD_CHIP', 1, '체'),
    (19053, NULL, 18024, 'WORD_CHIP', 2, '선택'),
    (19054, NULL, 18024, 'WORD_CHIP', 3, '확정'),
    (19055, NULL, 18024, 'WORD_CHIP', 4, '삭제'),
    (19056, NULL, 18025, 'WORD_CHIP', 1, '묶음'),
    (19057, NULL, 18025, 'WORD_CHIP', 2, '처리'),
    (19058, NULL, 18025, 'WORD_CHIP', 3, '삭제'),
    (19059, NULL, 18025, 'WORD_CHIP', 4, '검색');

INSERT INTO tbl_festival_part_evidence (part_id, locator_id) VALUES
    (19001, 2301),
    (19002, 2302),
    (19003, 2303),
    (19004, 2304),
    (19005, 2305),
    (19006, 2306),
    (19007, 2307),
    (19008, 2308),
    (19009, 2309),
    (19010, 2301),
    (19011, 2301),
    (19012, 2301),
    (19013, 2301),
    (19014, 2301),
    (19015, 2301),
    (19016, 2305),
    (19017, 2305),
    (19018, 2305),
    (19019, 2305),
    (19020, 2305),
    (19021, 2305),
    (19022, 2307),
    (19023, 2307),
    (19024, 2307),
    (19025, 2307),
    (19026, 2307),
    (19027, 2307),
    (19028, 2301),
    (19029, 2301),
    (19030, 2302),
    (19031, 2303),
    (19032, 2303),
    (19033, 2303),
    (19034, 2304),
    (19035, 2305),
    (19036, 2305),
    (19037, 2305),
    (19038, 2306),
    (19039, 2307),
    (19040, 2307),
    (19041, 2307),
    (19042, 2308),
    (19043, 2309),
    (19044, 2309),
    (19045, 2309),
    (19046, 2301),
    (19047, 2302);

INSERT INTO tbl_festival_solution (festival_question_id, answer_role, answer_slot, part_id) VALUES
    (18001, 'BINGO_CELL', 1, 19001),
    (18002, 'BINGO_CELL', 1, 19002),
    (18003, 'BINGO_CELL', 1, 19003),
    (18004, 'BINGO_CELL', 1, 19004),
    (18005, 'BINGO_CELL', 1, 19005),
    (18006, 'BINGO_CELL', 1, 19006),
    (18007, 'BINGO_CELL', 1, 19007),
    (18008, 'BINGO_CELL', 1, 19008),
    (18009, 'BINGO_CELL', 1, 19009),
    (18010, 'WRONG_CLAIM', 1, 19011),
    (18010, 'REBUTTAL_EVIDENCE', 1, 19013),
    (18011, 'WRONG_CLAIM', 1, 19017),
    (18011, 'REBUTTAL_EVIDENCE', 1, 19019),
    (18012, 'WRONG_CLAIM', 1, 19024),
    (18012, 'REBUTTAL_EVIDENCE', 1, 19025),
    (18013, 'MATCH_CARD', 1, 19029),
    (18015, 'MATCH_CARD', 1, 19033),
    (18017, 'MATCH_CARD', 1, 19037),
    (18019, 'MATCH_CARD', 1, 19041),
    (18021, 'MATCH_CARD', 1, 19045),
    (18023, 'BLANK_CHIP', 1, 19048),
    (18023, 'BLANK_CHIP', 2, 19049),
    (18024, 'BLANK_CHIP', 1, 19052),
    (18024, 'BLANK_CHIP', 2, 19053),
    (18025, 'BLANK_CHIP', 1, 19056),
    (18025, 'BLANK_CHIP', 2, 19057);

INSERT INTO tbl_festival_play (play_id, festival_question_id, entrant_id, action_kind, is_correct, score_delta, reaction_ms, played_at) VALUES
    (20001, 18001, 16001, 'SUBMIT', TRUE, 1, 500, CURRENT_TIMESTAMP - interval '9 seconds');

INSERT INTO tbl_festival_play_choice (play_id, choice_role, choice_slot, part_id) VALUES
    (20001, 'BINGO_CELL', 1, 19001);

-- 첫 학습용 가짜 임베딩을 넣지 않습니다. 실제 모델로 1536차원을 채운 뒤 RAG 검색을 검증합니다.
-- 삭제 후 원본 정리 작업과 딸 초기화 성공 이력: 학습 데이터·보관 노트 유지 시나리오.
INSERT INTO tbl_source_cleanup (source_id,target_type,target_key,status_code,retry_count)
VALUES (2001,'FILE','fixtures/previous/db-basics.txt','CANCELLED',0),
       (2001,'GRAPH','graph:source:2001:previous','CANCELLED',0);
INSERT INTO tbl_daughter_reset (member_id,request_id,target_daughter_id,reset_at)
VALUES (1011,'00000000-0000-4000-8000-000000010111',99011,CURRENT_TIMESTAMP);
-- AI 추가 주관식의 개념·유형별 성공/실패 독립 재시도 이력.
INSERT INTO tbl_question (question_id,subtopic_id,concept_keys,question_kind,subjective_kind,prompt,model_answer,grading_criteria,keywords,hint_block_id)
VALUES (2801,2101,ARRAY['source:2001:PK'],'WRITTEN_ANSWER','DEFINITION',
        '기본키가 필요한 이유를 간단히 설명하세요.','행을 고유하게 식별하기 위해 필요하다.',
        '고유 식별 역할을 설명하면 인정',ARRAY['고유','식별'],2401);
INSERT INTO tbl_question_evidence(question_id,locator_id) VALUES (2801,2301);
INSERT INTO tbl_source_processing_attempt
    (source_id,stage_code,attempt_no,status_code,validation_result,finished_at,applied_at,failure_code)
SELECT 2001,'CONTENT_GENERATION',
    COALESCE((SELECT max(attempt_no) FROM tbl_source_processing_attempt WHERE source_id=2001 AND stage_code='CONTENT_GENERATION'),0)+v.n,
    v.state,v.metadata,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP,v.failure_code
FROM (VALUES
    (1,'COMPLETED','{"purpose":"EXTRA_QUESTION","subtopicId":2101,"conceptKey":"source:2001:PK","subjectiveKind":"DEFINITION","requestId":"fixture-extra-definition","generatedQuestionId":2801}',NULL),
    (2,'FAILED','{"purpose":"EXTRA_QUESTION","subtopicId":2101,"conceptKey":"source:2001:PK","subjectiveKind":"APPLICATION","requestId":"fixture-extra-application"}','AI_SERVICE_UNAVAILABLE')
) AS v(n,state,metadata,failure_code);

SELECT setval(pg_get_serial_sequence('tbl_member','member_id'), GREATEST(COALESCE(MAX(member_id),1),1), COUNT(*)>0) FROM tbl_member;
SELECT setval(pg_get_serial_sequence('tbl_session','session_id'), GREATEST(COALESCE(MAX(session_id),1),1), COUNT(*)>0) FROM tbl_session;
SELECT setval(pg_get_serial_sequence('tbl_password_reset','password_reset_id'), GREATEST(COALESCE(MAX(password_reset_id),1),1), COUNT(*)>0) FROM tbl_password_reset;
SELECT setval(pg_get_serial_sequence('tbl_withdrawal','withdrawal_id'), GREATEST(COALESCE(MAX(withdrawal_id),1),1), COUNT(*)>0) FROM tbl_withdrawal;
SELECT setval(pg_get_serial_sequence('tbl_subscription_period','subscription_period_id'), GREATEST(COALESCE(MAX(subscription_period_id),1),1), COUNT(*)>0) FROM tbl_subscription_period;
SELECT setval(pg_get_serial_sequence('tbl_daughter','daughter_id'), GREATEST(COALESCE(MAX(daughter_id),1),1), COUNT(*)>0) FROM tbl_daughter;
SELECT setval(pg_get_serial_sequence('tbl_daughter_reset','daughter_reset_id'), GREATEST(COALESCE(MAX(daughter_reset_id),1),1), COUNT(*)>0) FROM tbl_daughter_reset;
SELECT setval(pg_get_serial_sequence('tbl_emotion_assessment','emotion_assessment_id'), GREATEST(COALESCE(MAX(emotion_assessment_id),1),1), COUNT(*)>0) FROM tbl_emotion_assessment;
SELECT setval(pg_get_serial_sequence('tbl_runaway','runaway_id'), GREATEST(COALESCE(MAX(runaway_id),1),1), COUNT(*)>0) FROM tbl_runaway;
SELECT setval(pg_get_serial_sequence('tbl_ending_catalog','ending_id'), GREATEST(COALESCE(MAX(ending_id),1),1), COUNT(*)>0) FROM tbl_ending_catalog;
SELECT setval(pg_get_serial_sequence('tbl_source','source_id'), GREATEST(COALESCE(MAX(source_id),1),1), COUNT(*)>0) FROM tbl_source;
SELECT setval(pg_get_serial_sequence('tbl_source_cleanup','cleanup_id'), GREATEST(COALESCE(MAX(cleanup_id),1),1), COUNT(*)>0) FROM tbl_source_cleanup;
SELECT setval(pg_get_serial_sequence('tbl_source_preset','preset_id'), GREATEST(COALESCE(MAX(preset_id),1),1), COUNT(*)>0) FROM tbl_source_preset;
SELECT setval(pg_get_serial_sequence('tbl_member_material','material_id'), GREATEST(COALESCE(MAX(material_id),1),1), COUNT(*)>0) FROM tbl_member_material;
SELECT setval(pg_get_serial_sequence('tbl_source_processing_attempt','source_attempt_id'), GREATEST(COALESCE(MAX(source_attempt_id),1),1), COUNT(*)>0) FROM tbl_source_processing_attempt;
SELECT setval(pg_get_serial_sequence('tbl_source_locator','locator_id'), GREATEST(COALESCE(MAX(locator_id),1),1), COUNT(*)>0) FROM tbl_source_locator;
SELECT setval(pg_get_serial_sequence('tbl_source_chunk','chunk_id'), GREATEST(COALESCE(MAX(chunk_id),1),1), COUNT(*)>0) FROM tbl_source_chunk;
SELECT setval(pg_get_serial_sequence('tbl_subtopic','subtopic_id'), GREATEST(COALESCE(MAX(subtopic_id),1),1), COUNT(*)>0) FROM tbl_subtopic;
SELECT setval(pg_get_serial_sequence('tbl_note_block','block_id'), GREATEST(COALESCE(MAX(block_id),1),1), COUNT(*)>0) FROM tbl_note_block;
SELECT setval(pg_get_serial_sequence('tbl_archived_note','archived_note_id'), GREATEST(COALESCE(MAX(archived_note_id),1),1), COUNT(*)>0) FROM tbl_archived_note;
SELECT setval(pg_get_serial_sequence('tbl_subject_progress','progress_id'), GREATEST(COALESCE(MAX(progress_id),1),1), COUNT(*)>0) FROM tbl_subject_progress;
SELECT setval(pg_get_serial_sequence('tbl_month_plan','month_plan_id'), GREATEST(COALESCE(MAX(month_plan_id),1),1), COUNT(*)>0) FROM tbl_month_plan;
SELECT setval(pg_get_serial_sequence('tbl_action_slot','slot_id'), GREATEST(COALESCE(MAX(slot_id),1),1), COUNT(*)>0) FROM tbl_action_slot;
SELECT setval(pg_get_serial_sequence('tbl_question','question_id'), GREATEST(COALESCE(MAX(question_id),1),1), COUNT(*)>0) FROM tbl_question;
SELECT setval(pg_get_serial_sequence('tbl_question_option','option_id'), GREATEST(COALESCE(MAX(option_id),1),1), COUNT(*)>0) FROM tbl_question_option;
SELECT setval(pg_get_serial_sequence('tbl_slot_question','slot_question_id'), GREATEST(COALESCE(MAX(slot_question_id),1),1), COUNT(*)>0) FROM tbl_slot_question;
SELECT setval(pg_get_serial_sequence('tbl_slot_option','slot_option_id'), GREATEST(COALESCE(MAX(slot_option_id),1),1), COUNT(*)>0) FROM tbl_slot_option;
SELECT setval(pg_get_serial_sequence('tbl_hint_usage','hint_usage_id'), GREATEST(COALESCE(MAX(hint_usage_id),1),1), COUNT(*)>0) FROM tbl_hint_usage;
SELECT setval(pg_get_serial_sequence('tbl_flashcard','card_id'), GREATEST(COALESCE(MAX(card_id),1),1), COUNT(*)>0) FROM tbl_flashcard;
SELECT setval(pg_get_serial_sequence('tbl_slot_flashcard','slot_flashcard_id'), GREATEST(COALESCE(MAX(slot_flashcard_id),1),1), COUNT(*)>0) FROM tbl_slot_flashcard;
SELECT setval(pg_get_serial_sequence('tbl_saved_flashcard','saved_card_id'), GREATEST(COALESCE(MAX(saved_card_id),1),1), COUNT(*)>0) FROM tbl_saved_flashcard;
SELECT setval(pg_get_serial_sequence('tbl_chat','chat_id'), GREATEST(COALESCE(MAX(chat_id),1),1), COUNT(*)>0) FROM tbl_chat;
SELECT setval(pg_get_serial_sequence('tbl_festival','festival_id'), GREATEST(COALESCE(MAX(festival_id),1),1), COUNT(*)>0) FROM tbl_festival;
SELECT setval(pg_get_serial_sequence('tbl_festival_opponent','opponent_id'), GREATEST(COALESCE(MAX(opponent_id),1),1), COUNT(*)>0) FROM tbl_festival_opponent;
SELECT setval(pg_get_serial_sequence('tbl_festival_entrant','entrant_id'), GREATEST(COALESCE(MAX(entrant_id),1),1), COUNT(*)>0) FROM tbl_festival_entrant;
SELECT setval(pg_get_serial_sequence('tbl_festival_match','match_id'), GREATEST(COALESCE(MAX(match_id),1),1), COUNT(*)>0) FROM tbl_festival_match;
SELECT setval(pg_get_serial_sequence('tbl_festival_question','festival_question_id'), GREATEST(COALESCE(MAX(festival_question_id),1),1), COUNT(*)>0) FROM tbl_festival_question;
SELECT setval(pg_get_serial_sequence('tbl_festival_part','part_id'), GREATEST(COALESCE(MAX(part_id),1),1), COUNT(*)>0) FROM tbl_festival_part;
SELECT setval(pg_get_serial_sequence('tbl_festival_play','play_id'), GREATEST(COALESCE(MAX(play_id),1),1), COUNT(*)>0) FROM tbl_festival_play;
SELECT setval(pg_get_serial_sequence('tbl_festival_rank_rule','rank_rule_id'), GREATEST(COALESCE(MAX(rank_rule_id),1),1), COUNT(*)>0) FROM tbl_festival_rank_rule;
SELECT setval(pg_get_serial_sequence('tbl_item','item_id'), GREATEST(COALESCE(MAX(item_id),1),1), COUNT(*)>0) FROM tbl_item;
SELECT setval(pg_get_serial_sequence('tbl_shop_offer','offer_id'), GREATEST(COALESCE(MAX(offer_id),1),1), COUNT(*)>0) FROM tbl_shop_offer;
SELECT setval(pg_get_serial_sequence('tbl_inventory','inventory_id'), GREATEST(COALESCE(MAX(inventory_id),1),1), COUNT(*)>0) FROM tbl_inventory;
SELECT setval(pg_get_serial_sequence('tbl_purchase','purchase_id'), GREATEST(COALESCE(MAX(purchase_id),1),1), COUNT(*)>0) FROM tbl_purchase;
SELECT setval(pg_get_serial_sequence('tbl_bundle_draw','draw_id'), GREATEST(COALESCE(MAX(draw_id),1),1), COUNT(*)>0) FROM tbl_bundle_draw;
SELECT setval(pg_get_serial_sequence('tbl_item_use','item_use_id'), GREATEST(COALESCE(MAX(item_use_id),1),1), COUNT(*)>0) FROM tbl_item_use;
SELECT setval(pg_get_serial_sequence('tbl_room_placement','placement_id'), GREATEST(COALESCE(MAX(placement_id),1),1), COUNT(*)>0) FROM tbl_room_placement;
SELECT setval(pg_get_serial_sequence('tbl_ranking_group','ranking_group_id'), GREATEST(COALESCE(MAX(ranking_group_id),1),1), COUNT(*)>0) FROM tbl_ranking_group;
SELECT setval(pg_get_serial_sequence('tbl_debug_adjustment','debug_adjustment_id'), GREATEST(COALESCE(MAX(debug_adjustment_id),1),1), COUNT(*)>0) FROM tbl_debug_adjustment;
COMMIT;

