-- 06_seed_advanced.sql | 20개 고도화 기능의 테스트 시작 상태
BEGIN;
SET LOCAL search_path TO public;

-- 고정 프리셋에만 사용되는 두 번째 학습 자료.
INSERT INTO tbl_source (source_id, content_hash, file_format, size_bytes, original_storage_key) VALUES
    (2002, 'b786206c3dbce768092ddac56352cefcee727a243150017dcb0b13ec9992d96e', 'TXT', 250, 'fixtures/db-index.txt');

INSERT INTO tbl_source_processing_attempt (source_attempt_id, source_id, stage_code, attempt_no, status_code, failure_reason, failure_code, started_at, finished_at, applied_at) VALUES
    (2206, 2002, 'TEXT_EXTRACTION', 1, 'COMPLETED', NULL, NULL, CURRENT_TIMESTAMP - interval '2 days', CURRENT_TIMESTAMP - interval '2 days', CURRENT_TIMESTAMP - interval '2 days'),
    (2207, 2002, 'INDEXING', 1, 'COMPLETED', NULL, NULL, CURRENT_TIMESTAMP - interval '2 days', CURRENT_TIMESTAMP - interval '2 days', CURRENT_TIMESTAMP - interval '2 days'),
    (2208, 2002, 'CONCEPT_EXTRACTION', 1, 'COMPLETED', NULL, NULL, CURRENT_TIMESTAMP - interval '2 days', CURRENT_TIMESTAMP - interval '2 days', CURRENT_TIMESTAMP - interval '2 days'),
    (2209, 2002, 'CURRICULUM', 1, 'COMPLETED', NULL, NULL, CURRENT_TIMESTAMP - interval '2 days', CURRENT_TIMESTAMP - interval '2 days', CURRENT_TIMESTAMP - interval '2 days'),
    (2210, 2002, 'CONTENT_GENERATION', 1, 'COMPLETED', NULL, NULL, CURRENT_TIMESTAMP - interval '2 days', CURRENT_TIMESTAMP - interval '2 days', CURRENT_TIMESTAMP - interval '2 days');

INSERT INTO tbl_source_locator (locator_id, source_id, line_start, line_end) VALUES
    (2310, 2002, 1, 1),
    (2311, 2002, 2, 2),
    (2312, 2002, 3, 3);

INSERT INTO tbl_source_chunk (chunk_id, locator_id, chunk_text) VALUES
    (2310, 2310, '인덱스는 검색에 필요한 행을 빠르게 찾도록 돕는 자료 구조이다.'),
    (2311, 2311, 'B-tree 인덱스는 동등 조건과 범위 조건을 찾는 데 사용된다.'),
    (2312, 2312, '인덱스가 추가되면 저장 공간과 쓰기 비용이 증가할 수 있다.');

INSERT INTO tbl_subtopic (subtopic_id, source_id, subtopic_title, sort_no, note_prepared_at) VALUES
    (2104, 2002, '인덱스', 1, CURRENT_TIMESTAMP - interval '2 days');

INSERT INTO tbl_subtopic_concept (subtopic_id, concept_key) VALUES
    (2104, 'source:2002:INDEX'),
    (2104, 'source:2002:BTREE'),
    (2104, 'source:2002:COST');

INSERT INTO tbl_note_block (block_id, subtopic_id, block_no, block_type, render_payload) VALUES
    (2410, 2104, 1, 'QA', '{"question":"인덱스의 의미는 무엇인가요?","answer":"인덱스는 검색에 필요한 행을 빠르게 찾도록 돕는 자료 구조이다.","content":"인덱스 → 인덱스는 검색에 필요한 행을 빠르게 찾도록 돕는 자료 구조이다."}'::jsonb),
    (2411, 2104, 2, 'QA', '{"question":"B-tree의 의미는 무엇인가요?","answer":"B-tree 인덱스는 동등 조건과 범위 조건을 찾는 데 사용된다.","content":"B-tree → B-tree 인덱스는 동등 조건과 범위 조건을 찾는 데 사용된다."}'::jsonb),
    (2412, 2104, 3, 'QA', '{"question":"인덱스 비용의 의미는 무엇인가요?","answer":"인덱스가 추가되면 저장 공간과 쓰기 비용이 증가할 수 있다.","content":"인덱스 비용 → 인덱스가 추가되면 저장 공간과 쓰기 비용이 증가할 수 있다."}'::jsonb);

INSERT INTO tbl_note_block_evidence (block_id, locator_id, evidence_excerpt) VALUES
    (2410, 2310, '인덱스는 검색에 필요한 행을 빠르게 찾도록 돕는 자료 구조이다.'),
    (2411, 2311, 'B-tree 인덱스는 동등 조건과 범위 조건을 찾는 데 사용된다.'),
    (2412, 2312, '인덱스가 추가되면 저장 공간과 쓰기 비용이 증가할 수 있다.');

INSERT INTO tbl_flashcard (card_id, subtopic_id, term, meaning, locator_id) VALUES
    (2510, 2104, '인덱스', '인덱스는 검색에 필요한 행을 빠르게 찾도록 돕는 자료 구조이다.', 2310),
    (2511, 2104, 'B-tree', 'B-tree 인덱스는 동등 조건과 범위 조건을 찾는 데 사용된다.', 2311),
    (2512, 2104, '인덱스 비용', '인덱스가 추가되면 저장 공간과 쓰기 비용이 증가할 수 있다.', 2312);

INSERT INTO tbl_question (question_id, subtopic_id, concept_keys, question_kind, subjective_kind, prompt, truth_answer, model_answer, grading_criteria, keywords, hint_block_id) VALUES
    (2628, 2104, ARRAY['source:2002:INDEX'], 'TIMED_OX', NULL, '인덱스는 검색에 필요한 행을 찾도록 돕는다', TRUE, NULL, NULL, NULL, 2410),
    (2629, 2104, ARRAY['source:2002:INDEX'], 'MULTIPLE_CHOICE', NULL, '인덱스에 대한 올바른 설명은?', NULL, NULL, NULL, NULL, 2410),
    (2630, 2104, ARRAY['source:2002:INDEX'], 'WRITTEN_ANSWER', 'DEFINITION', '인덱스의 핵심 역할을 한 문장으로 설명하세요.', NULL, '인덱스는 검색에 필요한 행을 빠르게 찾도록 돕는 자료 구조이다.', '인덱스의 역할을 원문과 일치하게 설명', ARRAY['인덱스'], 2410),
    (2631, 2104, ARRAY['source:2002:BTREE'], 'TIMED_OX', NULL, 'B-tree는 범위 검색을 할 수 없다', FALSE, NULL, NULL, NULL, 2411),
    (2632, 2104, ARRAY['source:2002:BTREE'], 'MULTIPLE_CHOICE', NULL, 'B-tree에 대한 올바른 설명은?', NULL, NULL, NULL, NULL, 2411),
    (2633, 2104, ARRAY['source:2002:BTREE'], 'WRITTEN_ANSWER', 'APPLICATION', 'B-tree의 핵심 역할을 한 문장으로 설명하세요.', NULL, 'B-tree 인덱스는 동등 조건과 범위 조건을 찾는 데 사용된다.', 'B-tree의 역할을 원문과 일치하게 설명', ARRAY['B-tree'], 2411),
    (2634, 2104, ARRAY['source:2002:COST'], 'TIMED_OX', NULL, '인덱스 추가로 저장 공간과 쓰기 비용이 증가할 수 있다', TRUE, NULL, NULL, NULL, 2412),
    (2635, 2104, ARRAY['source:2002:COST'], 'MULTIPLE_CHOICE', NULL, '인덱스 비용에 대한 올바른 설명은?', NULL, NULL, NULL, NULL, 2412),
    (2636, 2104, ARRAY['source:2002:COST'], 'WRITTEN_ANSWER', 'COMPARISON', '인덱스 비용의 핵심 역할을 한 문장으로 설명하세요.', NULL, '인덱스가 추가되면 저장 공간과 쓰기 비용이 증가할 수 있다.', '저장 공간의 역할을 원문과 일치하게 설명', ARRAY['저장 공간'], 2412);

INSERT INTO tbl_question_option (option_id, question_id, option_no, option_text, is_correct) VALUES
    (2737, 2629, 1, '인덱스는 검색에 필요한 행을 빠르게 찾도록 돕는 자료 구조이다.', TRUE),
    (2738, 2629, 2, '테이블의 모든 행을 삭제한다.', FALSE),
    (2739, 2629, 3, '항상 변경을 취소하고 확정한다.', FALSE),
    (2740, 2629, 4, '관계형 DB에서는 사용할 수 없다.', FALSE),
    (2741, 2632, 1, 'B-tree 인덱스는 동등 조건과 범위 조건을 찾는 데 사용된다.', TRUE),
    (2742, 2632, 2, '테이블의 모든 행을 삭제한다.', FALSE),
    (2743, 2632, 3, '항상 변경을 취소하고 확정한다.', FALSE),
    (2744, 2632, 4, '관계형 DB에서는 사용할 수 없다.', FALSE),
    (2745, 2635, 1, '인덱스가 추가되면 저장 공간과 쓰기 비용이 증가할 수 있다.', TRUE),
    (2746, 2635, 2, '테이블의 모든 행을 삭제한다.', FALSE),
    (2747, 2635, 3, '항상 변경을 취소하고 확정한다.', FALSE),
    (2748, 2635, 4, '관계형 DB에서는 사용할 수 없다.', FALSE);

INSERT INTO tbl_question_evidence (question_id, locator_id) VALUES
    (2628, 2310),
    (2629, 2310),
    (2630, 2310),
    (2631, 2311),
    (2632, 2311),
    (2633, 2311),
    (2634, 2312),
    (2635, 2312),
    (2636, 2312);
INSERT INTO tbl_member (member_id, nickname, email, joined_at, terms_agreed_at, privacy_agreed_at, last_login_at, free_hint_next_reset_at, free_hints_used_in_cycle, gold_balance) VALUES
    (1101, 'paid', 'paid@example.test', CURRENT_TIMESTAMP - interval '31 days', CURRENT_TIMESTAMP - interval '31 days', CURRENT_TIMESTAMP - interval '31 days', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + interval '24 hours', 2, 10000),
    (1102, 'expired', 'expired@example.test', CURRENT_TIMESTAMP - interval '31 days', CURRENT_TIMESTAMP - interval '31 days', CURRENT_TIMESTAMP - interval '31 days', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + interval '24 hours', 0, 2000),
    (1103, 'collector', 'collector@example.test', CURRENT_TIMESTAMP - interval '31 days', CURRENT_TIMESTAMP - interval '31 days', CURRENT_TIMESTAMP - interval '31 days', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + interval '24 hours', 0, 6000),
    (1104, 'partial', 'partial@example.test', CURRENT_TIMESTAMP - interval '31 days', CURRENT_TIMESTAMP - interval '31 days', CURRENT_TIMESTAMP - interval '31 days', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + interval '24 hours', 0, 3000),
    (1105, 'withdraw', 'withdraw@example.test', CURRENT_TIMESTAMP - interval '31 days', CURRENT_TIMESTAMP - interval '31 days', CURRENT_TIMESTAMP - interval '31 days', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + interval '24 hours', 0, 1000),
    (1106, 'inactive', 'inactive@example.test', CURRENT_TIMESTAMP - interval '31 days', CURRENT_TIMESTAMP - interval '31 days', CURRENT_TIMESTAMP - interval '31 days', CURRENT_TIMESTAMP - interval '20 days', CURRENT_TIMESTAMP + interval '24 hours', 0, 1000),
    (1107, 'social', NULL, CURRENT_TIMESTAMP - interval '31 days', CURRENT_TIMESTAMP - interval '31 days', CURRENT_TIMESTAMP - interval '31 days', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + interval '24 hours', 0, 1000);

INSERT INTO tbl_member_auth(member_id,password_hash,login_provider) SELECT member_id,crypt('Usertest!123',gen_salt('bf',10)),'EMAIL' FROM tbl_member WHERE member_id BETWEEN 1101 AND 1106;
INSERT INTO tbl_member_auth(member_id,login_provider,provider_subject) VALUES (1107,'KAKAO','dev-kakao-subject-1107');
-- 소셜 가입은 서명된 단기 토큰을 앱에서 발급합니다. 이미 등록된 제공자·subject는 재사용 거절 테스트에 사용합니다.

INSERT INTO tbl_session (member_id, jti, issued_at, last_activity_at, revoked_at, revoked_reason) VALUES
    (1106, '00000000-0000-4000-8000-000000001106', CURRENT_TIMESTAMP - interval '21 days', CURRENT_TIMESTAMP - interval '20 days', CURRENT_TIMESTAMP - interval '19 days', 'EXPIRED');

INSERT INTO tbl_password_reset (member_id, token_hash, issued_at, used_at, revoked_at) VALUES
    (1105, encode(digest('fixture-reset-token','sha256'),'hex'), CURRENT_TIMESTAMP - interval '5 minutes', NULL, NULL);

INSERT INTO tbl_withdrawal (member_id, requested_at, purge_not_before, cancelled_at) VALUES
    (1105, CURRENT_TIMESTAMP - interval '1 day', CURRENT_TIMESTAMP + interval '6 days', NULL),
    (1106, CURRENT_TIMESTAMP - interval '15 days', CURRENT_TIMESTAMP - interval '8 days', CURRENT_TIMESTAMP - interval '14 days');

INSERT INTO tbl_subscription_period (member_id, starts_at, ends_at) VALUES
    (1101, CURRENT_TIMESTAMP - interval '5 days', CURRENT_TIMESTAMP + interval '25 days'),
    (1102, CURRENT_TIMESTAMP - interval '31 days', CURRENT_TIMESTAMP - interval '1 day');

INSERT INTO tbl_daughter (daughter_id, member_id, daughter_name, birth_month, birth_day, lifecycle_state, current_game_year, current_game_month, affection, stress, knowledge, logic, agility, sensitivity) VALUES
    (2101, 1101, '나래', 6, 7, 'RAISING', 3, 3, 70, 40, 80, 60, 50, 30),
    (2102, 1102, '나래', 6, 7, 'RAISING', 1, 4, 55, 20, 10, 8, 6, 4),
    (2103, 1103, '나래', 6, 7, 'RAISING', 5, 2, 65, 10, 20, 15, 12, 12),
    (2104, 1104, '나래', 6, 7, 'RAISING', 1, 1, 50, 0, 0, 0, 0, 0),
    (2106, 1106, '나래', 6, 7, 'RAISING', 1, 2, 80, 10, 5, 3, 1, 2),
    (2107, 1107, '나래', 6, 7, 'RAISING', 1, 1, 50, 0, 0, 0, 0, 0);

INSERT INTO tbl_emotion_assessment (emotion_assessment_id, daughter_id, emotion_code) VALUES
    (6101, 2101, 'HAPPY'),
    (6102, 2102, 'NEUTRAL'),
    (6103, 2103, 'NEUTRAL'),
    (6104, 2104, 'NEUTRAL'),
    (6106, 2106, 'NEUTRAL'),
    (6107, 2107, 'NEUTRAL');

INSERT INTO tbl_source_preset (preset_id, source_id, preset_name) VALUES
    (1, 2001, '관계형 데이터베이스 기초'),
    (2, 2002, '인덱스 기초');

INSERT INTO tbl_source (source_id, content_hash, file_format, size_bytes, pdf_page_count, original_storage_key) VALUES
    (2005, encode(digest('fixture-large-pdf-metadata-only','sha256'),'hex'), 'PDF', 20971520, 100, 'fixtures/quota-large-metadata.pdf');

INSERT INTO tbl_source_locator (locator_id, source_id, page_no) VALUES
    (2399, 2005, 1);

INSERT INTO tbl_subtopic (subtopic_id, source_id, subtopic_title, sort_no, note_prepared_at) VALUES
    (2150, 2005, '구독 한도 검증용 PDF', 1, CURRENT_TIMESTAMP - interval '2 days');

INSERT INTO tbl_subtopic_concept (subtopic_id, concept_key) VALUES
    (2150, 'source:2005:QUOTA');

INSERT INTO tbl_note_block (block_id, subtopic_id, block_no, block_type, render_payload) VALUES
    (2499, 2150, 1, 'SUMMARY', '{"content":"구독 한도 경계값 확인용 메타데이터"}'::jsonb);

INSERT INTO tbl_note_block_evidence (block_id, locator_id, evidence_excerpt) VALUES
    (2499, 2399, '구독 한도 경계값 확인용 메타데이터');

INSERT INTO tbl_flashcard (card_id, subtopic_id, term, meaning, locator_id) VALUES
    (2590, 2150, '용량', '20MB', 2399),
    (2591, 2150, '쪽수', '100쪽', 2399),
    (2592, 2150, '기존 과목', '유지 가능', 2399);

INSERT INTO tbl_source_processing_attempt (source_id, stage_code, attempt_no, status_code, started_at, finished_at, applied_at) VALUES
    (2005, 'TEXT_EXTRACTION', 1, 'COMPLETED', CURRENT_TIMESTAMP - interval '2 days', CURRENT_TIMESTAMP - interval '2 days', CURRENT_TIMESTAMP - interval '2 days'),
    (2005, 'INDEXING', 1, 'COMPLETED', CURRENT_TIMESTAMP - interval '2 days', CURRENT_TIMESTAMP - interval '2 days', CURRENT_TIMESTAMP - interval '2 days'),
    (2005, 'CONCEPT_EXTRACTION', 1, 'COMPLETED', CURRENT_TIMESTAMP - interval '2 days', CURRENT_TIMESTAMP - interval '2 days', CURRENT_TIMESTAMP - interval '2 days'),
    (2005, 'CURRICULUM', 1, 'COMPLETED', CURRENT_TIMESTAMP - interval '2 days', CURRENT_TIMESTAMP - interval '2 days', CURRENT_TIMESTAMP - interval '2 days'),
    (2005, 'CONTENT_GENERATION', 1, 'COMPLETED', CURRENT_TIMESTAMP - interval '2 days', CURRENT_TIMESTAMP - interval '2 days', CURRENT_TIMESTAMP - interval '2 days');

INSERT INTO tbl_member_material (material_id, member_id, source_id, material_name, quota_locked) VALUES
    (3101, 1101, 2001, 'db-basics.txt', FALSE),
    (3111, 1101, 2002, '인덱스 기초', FALSE),
    (3102, 1102, 2005, '구독 한도 검증용 PDF', TRUE),
    (3112, 1102, 2001, 'db-basics.txt', TRUE),
    (3104, 1104, 2002, '인덱스 기초', FALSE);

INSERT INTO tbl_member_material_preset (material_id, preset_id) VALUES
    (3111, 2),
    (3104, 2);

INSERT INTO tbl_subject_progress (progress_id, material_id, current_subtopic_id) VALUES
    (4101, 3101, 2102),
    (4111, 3111, 2104),
    (4102, 3102, 2150),
    (4112, 3112, 2101),
    (4104, 3104, 2104);

INSERT INTO tbl_chapter_unlock (progress_id, subtopic_id, flashcard_reward_granted) VALUES
    (4101, 2101, TRUE),
    (4101, 2102, FALSE),
    (4111, 2104, FALSE),
    (4102, 2150, FALSE),
    (4112, 2101, TRUE),
    (4104, 2104, FALSE);

INSERT INTO tbl_inventory (inventory_id, member_id, item_id, quantity) VALUES
    (21000, 1101, 1, 2),
    (21001, 1101, 2, 1),
    (21002, 1101, 3, 1),
    (21003, 1101, 4, 1),
    (21004, 1101, 5, 1),
    (21005, 1101, 6, 1),
    (21006, 1101, 8, 1),
    (21007, 1101, 13, 1),
    (21008, 1101, 17, 2),
    (21009, 1101, 18, 2),
    (21010, 1101, 19, 1),
    (21011, 1101, 20, 1),
    (21012, 1101, 21, 1),
    (21013, 1103, 7, 1),
    (21014, 1103, 8, 1),
    (21015, 1103, 9, 1),
    (21016, 1103, 10, 1),
    (21017, 1103, 11, 1),
    (21018, 1103, 12, 1),
    (21019, 1103, 13, 1),
    (21020, 1103, 14, 1),
    (21021, 1103, 15, 1),
    (21022, 1104, 7, 1),
    (21023, 1104, 12, 1),
    (21024, 1104, 9, 1),
    (21025, 1104, 10, 1),
    (21026, 1104, 14, 1);

INSERT INTO tbl_room_placement (member_id, spot_code, item_id) VALUES
    (1101, 'DESK', 3),
    (1101, 'FLOOR', 6);

INSERT INTO tbl_daughter_worn_item (daughter_id, hair_item_id, outfit_item_id) VALUES
    (2101, 8, 13),
    (2103, 11, 15),
    (2104, 9, 14);

INSERT INTO tbl_purchase (purchase_id, member_id, offer_id, quantity, gold_paid_amount, request_id) VALUES
    (22001, 1101, 13, 1, 1000, '00000000-0000-4000-8000-000000022001'),
    (22002, 1101, 2, 2, 600, '00000000-0000-4000-8000-000000022002');

-- 성공한 구매 응답과 기존 요청의 확률 버전/확률표를 회원 멱등성 기록에 보관합니다.
UPDATE tbl_member
SET idempotency_records = idempotency_records || jsonb_build_object(
    '00000000-0000-4000-8000-000000022001',
    jsonb_build_object(
      'requestFingerprint', 'fixture:SHP-API-004:GOLD:fixture-odds-v1',
      'request', jsonb_build_object('payWith','GOLD','oddsVersion','fixture-odds-v1'),
      'httpStatus',201,
      'response',jsonb_build_object('purchaseId','22001','charged',1000,'balance',10600,'obtained',jsonb_build_object('itemId','8','name','단발','category','HAIR')),
      'completedAt',CURRENT_TIMESTAMP,
      'oddsSnapshot','{"HONEY_COOKIE":0.4,"WARM_MILK":0.4,"BOB_HAIR":0.025,"PONYTAIL_HAIR":0.025,"TWINTAIL_HAIR":0.025,"HALF_UP_HAIR":0.025,"SUMMER_DRESS":0.0333333333333333,"FOREST_OUTFIT":0.0333333333333333,"FESTIVAL_DRESS":0.0333333333333334}'::jsonb
    )
)
WHERE member_id=1101;

INSERT INTO tbl_bundle_draw (purchase_id, draw_no, reward_item_id, probability_at_draw) VALUES
    (22001, 1, 8, 0.025);

-- 실제 보유량은 테스트 시작 시점으로 설정. 사용된 간식/방어권・추가 힌트권의 이력도 보존.
INSERT INTO tbl_item_use(inventory_id,used_quantity,target_daughter_id,request_id)
SELECT inventory_id,1,2101,'00000000-0000-4000-8000-000000023001'::uuid FROM tbl_inventory WHERE member_id=1101 AND item_id=1;
INSERT INTO tbl_item_use(inventory_id,used_quantity,target_daughter_id,request_id)
SELECT inventory_id,1,2101,'00000000-0000-4000-8000-000000023002'::uuid FROM tbl_inventory WHERE member_id=1101 AND item_id=17;
INSERT INTO tbl_month_plan (month_plan_id, daughter_id, game_year, game_month, plan_state) VALUES
    (23001, 2101, 3, 3, 'IN_PROGRESS');

INSERT INTO tbl_action_slot (slot_id, month_plan_id, slot_no, activity_type, progress_id, subtopic_id, status_code, initial_stress, start_emotion_id) VALUES
    (23011, 23001, 1, 'MULTIPLE_CHOICE', 4101, 2102, 'IN_PROGRESS', 40, 6101),
    (23012, 23001, 2, 'REST', NULL, NULL, 'NOT_STARTED', NULL, NULL),
    (23013, 23001, 3, 'FLASHCARD', 4101, NULL, 'NOT_STARTED', NULL, NULL);

INSERT INTO tbl_slot_question (slot_question_id, slot_id, original_question_id, question_no, prompt_at_issue, opened_at) VALUES
    (24001, 23011, 2611, 1, 'SELECT에 대한 올바른 설명은?', CURRENT_TIMESTAMP);

INSERT INTO tbl_slot_option (slot_question_id, display_no, option_text_at_issue, correct_at_issue) VALUES
    (24001, 1, 'SELECT는 지정한 테이블에서 데이터를 조회한다.', TRUE),
    (24001, 2, '테이블의 모든 행을 삭제한다.', FALSE),
    (24001, 3, '항상 변경을 취소하고 확정한다.', FALSE),
    (24001, 4, '관계형 DB에서는 사용할 수 없다.', FALSE);

INSERT INTO tbl_slot_question (slot_question_id, slot_id, original_question_id, question_no, prompt_at_issue, opened_at) VALUES
    (24002, 23011, 2614, 2, 'WHERE에 대한 올바른 설명은?', NULL);

INSERT INTO tbl_slot_option (slot_question_id, display_no, option_text_at_issue, correct_at_issue) VALUES
    (24002, 1, 'WHERE는 조건을 만족하는 행을 선택한다.', TRUE),
    (24002, 2, '테이블의 모든 행을 삭제한다.', FALSE),
    (24002, 3, '항상 변경을 취소하고 확정한다.', FALSE),
    (24002, 4, '관계형 DB에서는 사용할 수 없다.', FALSE);

INSERT INTO tbl_slot_question (slot_question_id, slot_id, original_question_id, question_no, prompt_at_issue, opened_at) VALUES
    (24003, 23011, 2617, 3, 'JOIN에 대한 올바른 설명은?', NULL);

INSERT INTO tbl_slot_option (slot_question_id, display_no, option_text_at_issue, correct_at_issue) VALUES
    (24003, 1, 'JOIN은 관계를 이용하여 여러 테이블의 데이터를 결합한다.', TRUE),
    (24003, 2, '테이블의 모든 행을 삭제한다.', FALSE),
    (24003, 3, '항상 변경을 취소하고 확정한다.', FALSE),
    (24003, 4, '관계형 DB에서는 사용할 수 없다.', FALSE);

INSERT INTO tbl_ranking_group (ranking_group_id, ranking_month, tier_code, group_no) VALUES
    (23001, date_trunc('month',CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Seoul')::date, 'BRONZE', 1);

INSERT INTO tbl_ranking_entry (ranking_group_id, ranking_month, member_id, published_score) VALUES
    (23001, date_trunc('month',CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Seoul')::date, 1101, 950),
    (23001, date_trunc('month',CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Seoul')::date, 1102, 950),
    (23001, date_trunc('month',CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Seoul')::date, 1103, 800),
    (23001, date_trunc('month',CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Seoul')::date, 1104, NULL),
    (23001, date_trunc('month',CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Seoul')::date, 1106, 0);

-- 아래 경계값 데이터는 별도 09_seed_boundaries.sql에서 필요할 때만 추가합니다.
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

