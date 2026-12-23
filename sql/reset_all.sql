-- 대표 계정 및 선택한 시나리오 | 개인 로컬 개발 DB 전용: 71개 게임 테이블의 기존 데이터를 초기화합니다.
BEGIN;
-- 필요한 상황은 이 한 줄의 번호만 바꿉니다. 순서: user1~user8.
SET LOCAL dev_seed.members = '1001,1002,1004,1005,1207,1101,1102,1106';
SET LOCAL search_path TO public;
DO $$
BEGIN
    -- 프로젝트 데이터베이스 확인
    IF current_database() <> 'parenting_by_study' THEN
        RAISE EXCEPTION '프로젝트 DB에서만 초기화할 수 있습니다.';
    END IF;

    -- 프로젝트 전용 계정 확인
    IF current_user <> 'pbs_team' THEN
        RAISE EXCEPTION 'pbs_team 계정으로 실행해야 합니다.';
    END IF;

    -- 로컬 개발 환경 및 DB 소유자 확인
    IF NOT EXISTS (
        SELECT 1
        FROM pg_database d
        JOIN pg_db_role_setting s
            ON d.oid = s.setdatabase
            AND s.setrole = 0
        WHERE d.datname = current_database()
          AND pg_get_userbyid(d.datdba) = 'pbs_team'
          AND 'pbs.environment=local' = ANY(s.setconfig)
    ) THEN
        RAISE EXCEPTION '초기화가 허용된 로컬 개발 DB가 아닙니다.';
    END IF;

    IF (SELECT count(*) FROM information_schema.tables WHERE table_schema='public' AND table_type='BASE TABLE' AND left(table_name,4)='tbl_') <> 71 THEN
        RAISE EXCEPTION '스키마 71개가 먼저 준비되어야 합니다';
    END IF;
    IF (SELECT count(*) FROM information_schema.columns WHERE table_schema='public' AND left(table_name,4)='tbl_') <> 400 THEN
        RAISE EXCEPTION 'ERD 컬럼 400개가 먼저 준비되어야 합니다';
    END IF;
END $$;
SET CONSTRAINTS ALL DEFERRED;
TRUNCATE TABLE
    public.tbl_member,
    public.tbl_member_auth,
    public.tbl_session,
    public.tbl_password_reset,
    public.tbl_withdrawal,
    public.tbl_subscription_period,
    public.tbl_daughter,
    public.tbl_daughter_reset,
    public.tbl_emotion_assessment,
    public.tbl_runaway,
    public.tbl_ending_catalog,
    public.tbl_daughter_ending,
    public.tbl_source,
    public.tbl_source_cleanup,
    public.tbl_source_preset,
    public.tbl_member_material,
    public.tbl_member_material_preset,
    public.tbl_source_processing_attempt,
    public.tbl_source_locator,
    public.tbl_source_chunk,
    public.tbl_subtopic,
    public.tbl_subtopic_concept,
    public.tbl_note_block,
    public.tbl_note_block_evidence,
    public.tbl_archived_note,
    public.tbl_archived_note_chapter,
    public.tbl_subject_progress,
    public.tbl_chapter_unlock,
    public.tbl_month_plan,
    public.tbl_action_slot,
    public.tbl_action_result,
    public.tbl_question,
    public.tbl_question_option,
    public.tbl_question_evidence,
    public.tbl_slot_question,
    public.tbl_slot_option,
    public.tbl_hint_usage,
    public.tbl_flashcard,
    public.tbl_slot_flashcard,
    public.tbl_saved_flashcard,
    public.tbl_chat,
    public.tbl_rest_chat,
    public.tbl_chat_evidence,
    public.tbl_festival,
    public.tbl_festival_opponent,
    public.tbl_festival_entrant,
    public.tbl_festival_match,
    public.tbl_festival_match_side,
    public.tbl_festival_question,
    public.tbl_festival_question_evidence,
    public.tbl_festival_part,
    public.tbl_festival_part_evidence,
    public.tbl_festival_solution,
    public.tbl_festival_play,
    public.tbl_festival_play_choice,
    public.tbl_festival_rank_rule,
    public.tbl_festival_result,
    public.tbl_item,
    public.tbl_snack_effect,
    public.tbl_shop_offer,
    public.tbl_inventory,
    public.tbl_purchase,
    public.tbl_bundle_pool_item,
    public.tbl_bundle_draw,
    public.tbl_item_use,
    public.tbl_room_placement,
    public.tbl_appearance_image,
    public.tbl_daughter_worn_item,
    public.tbl_ranking_group,
    public.tbl_ranking_entry,
    public.tbl_debug_adjustment
RESTART IDENTITY;


SET LOCAL search_path TO public;
INSERT INTO tbl_ending_catalog (ending_id, ending_code, ending_name, grade_code, priority, access_code) VALUES
    (1, 'DEMON_KING', '마왕', 'S', 0, 'PAID'),
    (2, 'QUEEN', '여왕', 'S', 1, 'PAID'),
    (3, 'ROYAL_MAGE', '왕궁마법사', 'A', 2, 'PAID'),
    (4, 'CHANCELLOR', '재상', 'A', 3, 'PAID'),
    (5, 'JUDGE', '재판관', 'B', 4, 'PAID'),
    (6, 'KNIGHT', '기사', 'C', 5, 'PAID'),
    (7, 'WRITER', '작가', 'D', 6, 'FREE'),
    (8, 'TUTOR', '가정교사', 'D', 7, 'FREE'),
    (9, 'FARMER', '농부', 'E', 8, 'FREE'),
    (10, 'UNEMPLOYED', '무직', 'F', 9, 'FREE');

INSERT INTO tbl_festival_opponent (opponent_id, display_name) VALUES
    (1, '아린'),
    (2, '루나'),
    (3, '세라'),
    (4, '유나'),
    (5, '리안'),
    (6, '노엘'),
    (7, '미라');

INSERT INTO tbl_festival_rank_rule (rank_rule_id, place_code, grade_code, stat_bonus, gold_bonus) VALUES
    (1, 'WINNER', 'S', 3, 600),
    (2, 'RUNNER_UP', 'A', 2, 450),
    (3, 'SEMIFINALIST', 'B', 1, 300),
    (4, 'QUARTERFINALIST', 'C', 0, 150);

INSERT INTO tbl_item (item_id, item_code, item_name, category_code, effect_description) VALUES
    (1, 'HONEY_COOKIE', '꿀 쿠키', 'SNACK', '스트레스 15 회복'),
    (2, 'WARM_MILK', '따뜻한 우유', 'SNACK', '스트레스 20 회복, 호감도 +1'),
    (3, 'BOOKSHELF', '책장', 'FURNITURE', '지식 성장 보조 효과 검토안'),
    (4, 'HOURGLASS', '모래시계', 'FURNITURE', 'O/X 제한시간 +3초 검토안'),
    (5, 'SCALES', '저울 장식', 'FURNITURE', '논리 성장 보조 효과 검토안'),
    (6, 'SOFA', '푹신한 소파', 'FURNITURE', '휴식 스트레스 추가 회복 검토안'),
    (7, 'BASE_HAIR', '웨이브 땋은 머리', 'HAIR', '기본 머리'),
    (8, 'BOB_HAIR', '단발', 'HAIR', '보따리 외형'),
    (9, 'PONYTAIL_HAIR', '포니테일', 'HAIR', '보따리 외형'),
    (10, 'TWINTAIL_HAIR', '양갈래', 'HAIR', '보따리 외형'),
    (11, 'HALF_UP_HAIR', '반묶음', 'HAIR', '보따리 외형'),
    (12, 'BASE_OUTFIT', '카디건 원피스', 'OUTFIT', '기본 의상'),
    (13, 'SUMMER_DRESS', '여름 원피스', 'OUTFIT', '보따리 외형'),
    (14, 'FOREST_OUTFIT', '숲길 탐험복', 'OUTFIT', '보따리 외형'),
    (15, 'FESTIVAL_DRESS', '수확제 드레스', 'OUTFIT', '보따리 외형'),
    (16, 'CLOTH_BUNDLE', '보따리', 'BUNDLE', '간식 80%, 헤어 10%, 의상 10%'),
    (17, 'STRESS_SHIELD', '스트레스 방어권', 'FUNCTION_TICKET', '오답 스트레스 +20 차단'),
    (18, 'HINT_TICKET', '추가 힌트권', 'FUNCTION_TICKET', '무료 힌트 소진 뒤 1회'),
    (19, 'NICKNAME_CHANGE', '닉네임 변경권', 'FUNCTION_TICKET', '닉네임 변경'),
    (20, 'PROGRESS_RESET', '진도 초기화권', 'FUNCTION_TICKET', '과목 한 개 진도 초기화'),
    (21, 'CAREER_PREVIEW', '진로 미리보기', 'FUNCTION_TICKET', '현재 스탯 엔딩 후보 판정');

INSERT INTO tbl_snack_effect (item_id, stress_relief, affection_gain) VALUES
    (1, 15, 0),
    (2, 20, 1);

INSERT INTO tbl_shop_offer (offer_id,item_id,shop_code,currency_code,offered_price,visible_from,visible_until) VALUES
    (1,1,'GENERAL','GOLD',150,NULL,NULL),
    (2,17,'GENERAL','GOLD',300,NULL,NULL),
    (3,18,'GENERAL','GOLD',300,NULL,NULL),
    (4,19,'GENERAL','GOLD',400,NULL,NULL),
    (5,20,'GENERAL','GOLD',2000,NULL,NULL),
    (6,21,'GENERAL','GOLD',400,NULL,NULL),
    (7,1,'RANDOM','GOLD',150,date_trunc('month', CURRENT_TIMESTAMP),date_trunc('month', CURRENT_TIMESTAMP) + interval '1 month'),
    (8,2,'RANDOM','GOLD',150,date_trunc('month', CURRENT_TIMESTAMP),date_trunc('month', CURRENT_TIMESTAMP) + interval '1 month'),
    (9,3,'RANDOM','GOLD',2500,date_trunc('month', CURRENT_TIMESTAMP),date_trunc('month', CURRENT_TIMESTAMP) + interval '1 month'),
    (10,4,'RANDOM','GOLD',2500,date_trunc('month', CURRENT_TIMESTAMP),date_trunc('month', CURRENT_TIMESTAMP) + interval '1 month'),
    (11,5,'RANDOM','GOLD',3000,date_trunc('month', CURRENT_TIMESTAMP),date_trunc('month', CURRENT_TIMESTAMP) + interval '1 month'),
    (12,6,'RANDOM','GOLD',4000,date_trunc('month', CURRENT_TIMESTAMP),date_trunc('month', CURRENT_TIMESTAMP) + interval '1 month'),
    (13,16,'RANDOM','GOLD',1000,date_trunc('month', CURRENT_TIMESTAMP),date_trunc('month', CURRENT_TIMESTAMP) + interval '1 month');

INSERT INTO tbl_bundle_pool_item (bundle_item_id, candidate_item_id) VALUES
    (16, 1),
    (16, 2),
    (16, 8),
    (16, 9),
    (16, 10),
    (16, 11),
    (16, 13),
    (16, 14),
    (16, 15);

INSERT INTO tbl_appearance_image(item_id,growth_stage,image_path)
SELECT i.item_id,s.stage,format('/assets/test/%s/%s.png',lower(i.item_code),s.stage)
FROM tbl_item i CROSS JOIN (VALUES (12),(14),(16)) s(stage)
WHERE i.category_code IN ('HAIR','OUTFIT');
SELECT setval(pg_get_serial_sequence('tbl_ending_catalog','ending_id'),max(ending_id),true) FROM tbl_ending_catalog;
SELECT setval(pg_get_serial_sequence('tbl_festival_opponent','opponent_id'),max(opponent_id),true) FROM tbl_festival_opponent;
SELECT setval(pg_get_serial_sequence('tbl_festival_rank_rule','rank_rule_id'),max(rank_rule_id),true) FROM tbl_festival_rank_rule;
SELECT setval(pg_get_serial_sequence('tbl_item','item_id'),max(item_id),true) FROM tbl_item;
SELECT setval(pg_get_serial_sequence('tbl_shop_offer','offer_id'),max(offer_id),true) FROM tbl_shop_offer;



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

INSERT INTO tbl_emotion_assessment (emotion_assessment_id, daughter_id, emotion_code, assessed_at, game_year, game_month) VALUES
    (6002, 2002, 'NEUTRAL', CURRENT_TIMESTAMP - interval '1 day', 1, 1),
    (6003, 2003, 'NEUTRAL', CURRENT_TIMESTAMP - interval '1 day', 1, 1),
    (6004, 2004, 'NEUTRAL', CURRENT_TIMESTAMP - interval '1 day', 1, 9),
    (6005, 2005, 'DEPRESSED', CURRENT_TIMESTAMP - interval '1 day', 1, 8),
    (6006, 2006, 'NEUTRAL', CURRENT_TIMESTAMP - interval '1 day', 1, 1),
    (6007, 2007, 'NEUTRAL', CURRENT_TIMESTAMP - interval '1 day', 1, 3),
    (6008, 2008, 'NEUTRAL', CURRENT_TIMESTAMP - interval '1 day', 1, 9),
    (6009, 2009, 'NEUTRAL', CURRENT_TIMESTAMP - interval '1 day', 1, 9),
    (6010, 2010, 'NEUTRAL', CURRENT_TIMESTAMP - interval '1 day', 1, 9),
    (6012, 2012, 'NEUTRAL', CURRENT_TIMESTAMP - interval '1 day', 1, 1),
    (6013, 2013, 'NEUTRAL', CURRENT_TIMESTAMP - interval '1 day', 1, 1);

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

INSERT INTO tbl_emotion_assessment (emotion_assessment_id, daughter_id, emotion_code, game_year, game_month) VALUES
    (6014, 2014, 'NEUTRAL', 1, 9);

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

INSERT INTO tbl_emotion_assessment (emotion_assessment_id, daughter_id, emotion_code, game_year, game_month) VALUES
    (6015, 2015, 'NEUTRAL', 1, 9);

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



SET LOCAL search_path TO public;

INSERT INTO tbl_member (member_id, email, nickname, joined_at, terms_agreed_at, privacy_agreed_at, free_hint_next_reset_at, first_ending_at, gold_balance) VALUES
    (1207, 'ending.writer@example.test', 'writer', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP + interval '24 hours', NULL, 1000),
    (1208, 'ending.tutor@example.test', 'tutor', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP + interval '24 hours', NULL, 1000),
    (1209, 'ending.farmer@example.test', 'farmer', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP + interval '24 hours', NULL, 7030),
    (1210, 'ending.unemployed@example.test', 'unemployed', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP + interval '24 hours', NULL, 1000);

INSERT INTO tbl_member_auth(member_id,password_hash,login_provider) SELECT member_id,crypt('Usertest!123',gen_salt('bf',10)),'EMAIL' FROM tbl_member WHERE member_id IN (1207,1208,1209,1210);

INSERT INTO tbl_daughter (daughter_id, member_id, daughter_name, birth_month, birth_day, lifecycle_state, current_game_year, current_game_month, affection, stress, knowledge, logic, agility, sensitivity) VALUES
    (2207, 1207, '하늘', 9, 10, 'RAISING', 6, 12, 55, 30, 115, 50, 40, 180),
    (2208, 1208, '하늘', 9, 10, 'RAISING', 6, 12, 70, 30, 125, 70, 60, 105),
    (2209, 1209, '하늘', 9, 10, 'RAISING', 6, 12, 55, 40, 10, 10, 90, 10),
    (2210, 1210, '하늘', 9, 10, 'RAISING', 6, 12, 50, 25, 5, 5, 5, 5);

INSERT INTO tbl_emotion_assessment (emotion_assessment_id, daughter_id, emotion_code, assessed_at, game_year, game_month) VALUES
    (6207, 2207, 'NEUTRAL', CURRENT_TIMESTAMP - interval '1 hour', 6, 11),
    (6208, 2208, 'HAPPY', CURRENT_TIMESTAMP - interval '1 hour', 6, 11),
    (6209, 2209, 'NEUTRAL', CURRENT_TIMESTAMP - interval '1 hour', 6, 11),
    (6210, 2210, 'NEUTRAL', CURRENT_TIMESTAMP - interval '1 hour', 6, 11);

INSERT INTO tbl_member_material (material_id, member_id, source_id, material_name) VALUES
    (3207, 1207, 2001, 'db-basics.txt'),
    (3208, 1208, 2001, 'db-basics.txt'),
    (3209, 1209, 2001, 'db-basics.txt'),
    (3210, 1210, 2001, 'db-basics.txt');

INSERT INTO tbl_subject_progress (progress_id, material_id, current_subtopic_id) VALUES
    (4207, 3207, 2101),
    (4208, 3208, 2101),
    (4209, 3209, 2101),
    (4210, 3210, 2101);

INSERT INTO tbl_chapter_unlock (progress_id, subtopic_id, flashcard_reward_granted) VALUES
    (4207, 2101, TRUE),
    (4208, 2101, TRUE),
    (4209, 2101, TRUE),
    (4210, 2101, TRUE);

INSERT INTO tbl_month_plan (month_plan_id, daughter_id, game_year, game_month, plan_state) VALUES
    (30043, 2207, 1, 10, 'COMPLETED'),
    (30044, 2207, 2, 10, 'COMPLETED'),
    (30045, 2207, 3, 10, 'COMPLETED'),
    (30046, 2207, 4, 10, 'COMPLETED'),
    (30047, 2207, 5, 10, 'COMPLETED'),
    (30048, 2207, 6, 10, 'COMPLETED'),
    (30049, 2207, 6, 12, 'IN_PROGRESS'),
    (30050, 2208, 1, 10, 'COMPLETED'),
    (30051, 2208, 2, 10, 'COMPLETED'),
    (30052, 2208, 3, 10, 'COMPLETED'),
    (30053, 2208, 4, 10, 'COMPLETED'),
    (30054, 2208, 5, 10, 'COMPLETED'),
    (30055, 2208, 6, 10, 'COMPLETED'),
    (30056, 2208, 6, 12, 'IN_PROGRESS'),
    (30057, 2209, 1, 10, 'COMPLETED'),
    (30058, 2209, 2, 10, 'COMPLETED'),
    (30059, 2209, 3, 10, 'COMPLETED'),
    (30060, 2209, 4, 10, 'COMPLETED'),
    (30061, 2209, 5, 10, 'COMPLETED'),
    (30062, 2209, 6, 10, 'COMPLETED'),
    (30063, 2209, 6, 12, 'IN_PROGRESS'),
    (30064, 2210, 1, 10, 'COMPLETED'),
    (30065, 2210, 2, 10, 'COMPLETED'),
    (30066, 2210, 3, 10, 'COMPLETED'),
    (30067, 2210, 4, 10, 'COMPLETED'),
    (30068, 2210, 5, 10, 'COMPLETED'),
    (30069, 2210, 6, 10, 'COMPLETED'),
    (30070, 2210, 6, 12, 'IN_PROGRESS'),
    (30085, 2209, 1, 1, 'COMPLETED'),
    (30086, 2209, 1, 2, 'COMPLETED'),
    (30087, 2209, 1, 3, 'COMPLETED'),
    (30088, 2209, 1, 4, 'COMPLETED'),
    (30089, 2209, 1, 5, 'COMPLETED'),
    (30090, 2209, 1, 6, 'COMPLETED'),
    (30091, 2209, 1, 7, 'COMPLETED'),
    (30092, 2209, 1, 8, 'COMPLETED'),
    (30093, 2209, 1, 9, 'COMPLETED'),
    (30094, 2209, 1, 11, 'COMPLETED'),
    (30095, 2209, 1, 12, 'COMPLETED'),
    (30096, 2209, 2, 1, 'COMPLETED'),
    (30097, 2209, 2, 2, 'COMPLETED'),
    (30098, 2209, 2, 3, 'COMPLETED'),
    (30099, 2209, 2, 4, 'COMPLETED'),
    (30100, 2209, 2, 5, 'COMPLETED'),
    (30101, 2209, 2, 6, 'COMPLETED'),
    (30102, 2209, 2, 7, 'COMPLETED'),
    (30103, 2209, 2, 8, 'COMPLETED'),
    (30104, 2209, 2, 9, 'COMPLETED'),
    (30105, 2209, 2, 11, 'COMPLETED'),
    (30106, 2209, 2, 12, 'COMPLETED'),
    (30107, 2209, 3, 1, 'COMPLETED'),
    (30108, 2209, 3, 2, 'COMPLETED'),
    (30109, 2209, 3, 3, 'COMPLETED'),
    (30110, 2209, 3, 4, 'COMPLETED'),
    (30111, 2209, 3, 5, 'COMPLETED'),
    (30112, 2209, 3, 6, 'COMPLETED'),
    (30113, 2209, 3, 7, 'COMPLETED'),
    (30114, 2209, 3, 8, 'COMPLETED');

INSERT INTO tbl_action_slot (slot_id, month_plan_id, slot_no, activity_type, progress_id, subtopic_id, status_code, initial_stress, start_emotion_id) VALUES
    (31019, 30049, 1, 'REST', NULL, NULL, 'COMPLETED', 30, 6207),
    (31020, 30049, 2, 'REST', NULL, NULL, 'COMPLETED', 30, 6207),
    (31021, 30049, 3, 'REST', NULL, NULL, 'NOT_STARTED', NULL, NULL),
    (31022, 30056, 1, 'REST', NULL, NULL, 'COMPLETED', 30, 6208),
    (31023, 30056, 2, 'REST', NULL, NULL, 'COMPLETED', 30, 6208),
    (31024, 30056, 3, 'REST', NULL, NULL, 'NOT_STARTED', NULL, NULL),
    (31025, 30063, 1, 'REST', NULL, NULL, 'COMPLETED', 40, 6209),
    (31026, 30063, 2, 'REST', NULL, NULL, 'COMPLETED', 40, 6209),
    (31027, 30063, 3, 'REST', NULL, NULL, 'NOT_STARTED', NULL, NULL),
    (31028, 30070, 1, 'REST', NULL, NULL, 'COMPLETED', 25, 6210),
    (31029, 30070, 2, 'REST', NULL, NULL, 'COMPLETED', 25, 6210),
    (31030, 30070, 3, 'REST', NULL, NULL, 'NOT_STARTED', NULL, NULL),
    (31037, 30085, 1, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31038, 30085, 2, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31039, 30085, 3, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31040, 30086, 1, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31041, 30086, 2, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31042, 30086, 3, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31043, 30087, 1, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31044, 30087, 2, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31045, 30087, 3, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31046, 30088, 1, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31047, 30088, 2, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31048, 30088, 3, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31049, 30089, 1, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31050, 30089, 2, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31051, 30089, 3, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31052, 30090, 1, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31053, 30090, 2, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31054, 30090, 3, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31055, 30091, 1, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31056, 30091, 2, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31057, 30091, 3, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31058, 30092, 1, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31059, 30092, 2, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31060, 30092, 3, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31061, 30093, 1, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31062, 30093, 2, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31063, 30093, 3, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31064, 30094, 1, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31065, 30094, 2, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31066, 30094, 3, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31067, 30095, 1, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31068, 30095, 2, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31069, 30095, 3, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31070, 30096, 1, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31071, 30096, 2, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31072, 30096, 3, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31073, 30097, 1, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31074, 30097, 2, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31075, 30097, 3, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31076, 30098, 1, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31077, 30098, 2, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31078, 30098, 3, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31079, 30099, 1, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31080, 30099, 2, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31081, 30099, 3, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31082, 30100, 1, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31083, 30100, 2, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31084, 30100, 3, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31085, 30101, 1, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31086, 30101, 2, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31087, 30101, 3, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31088, 30102, 1, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31089, 30102, 2, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31090, 30102, 3, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31091, 30103, 1, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31092, 30103, 2, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31093, 30103, 3, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31094, 30104, 1, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31095, 30104, 2, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31096, 30104, 3, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31097, 30105, 1, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31098, 30105, 2, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31099, 30105, 3, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31100, 30106, 1, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31101, 30106, 2, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31102, 30106, 3, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31103, 30107, 1, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31104, 30107, 2, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31105, 30107, 3, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31106, 30108, 1, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31107, 30108, 2, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31108, 30108, 3, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31109, 30109, 1, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31110, 30109, 2, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31111, 30109, 3, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31112, 30110, 1, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31113, 30110, 2, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31114, 30110, 3, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31115, 30111, 1, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31116, 30111, 2, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31117, 30111, 3, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31118, 30112, 1, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31119, 30112, 2, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31120, 30112, 3, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31121, 30113, 1, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31122, 30113, 2, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31123, 30113, 3, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31124, 30114, 1, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31125, 30114, 2, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209),
    (31126, 30114, 3, 'TIMED_OX', 4209, 2101, 'COMPLETED', 0, 6209);

INSERT INTO tbl_action_result (slot_id, knowledge_delta, logic_delta, agility_delta, sensitivity_delta, stress_delta, affection_delta, gold_earned, applied_at) VALUES
    (31019, 0, 0, 0, 0, 0, 0, 0, CURRENT_TIMESTAMP - interval '1 hour'),
    (31020, 0, 0, 0, 0, 0, 0, 0, CURRENT_TIMESTAMP - interval '1 hour'),
    (31022, 0, 0, 0, 0, 0, 0, 0, CURRENT_TIMESTAMP - interval '1 hour'),
    (31023, 0, 0, 0, 0, 0, 0, 0, CURRENT_TIMESTAMP - interval '1 hour'),
    (31025, 0, 0, 0, 0, 0, 0, 0, CURRENT_TIMESTAMP - interval '1 hour'),
    (31026, 0, 0, 0, 0, 0, 0, 0, CURRENT_TIMESTAMP - interval '1 hour'),
    (31028, 0, 0, 0, 0, 0, 0, 0, CURRENT_TIMESTAMP - interval '1 hour'),
    (31029, 0, 0, 0, 0, 0, 0, 0, CURRENT_TIMESTAMP - interval '1 hour'),
    (31037, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31038, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31039, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31040, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31041, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31042, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31043, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31044, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31045, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31046, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31047, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31048, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31049, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31050, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31051, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31052, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31053, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31054, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31055, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31056, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31057, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31058, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31059, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31060, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31061, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31062, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31063, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31064, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31065, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31066, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31067, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31068, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31069, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31070, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31071, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31072, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31073, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31074, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31075, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31076, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31077, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31078, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31079, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31080, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31081, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31082, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31083, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31084, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31085, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31086, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31087, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31088, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31089, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31090, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31091, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31092, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31093, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31094, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31095, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31096, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31097, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31098, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31099, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31100, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31101, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31102, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31103, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31104, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31105, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31106, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31107, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31108, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31109, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31110, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31111, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31112, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31113, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31114, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31115, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31116, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31117, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31118, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31119, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31120, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31121, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31122, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31123, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31124, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31125, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days'),
    (31126, 0, 0, 1, 0, 20, 0, 67, CURRENT_TIMESTAMP - interval '3 days');

INSERT INTO tbl_slot_question (slot_question_id, slot_id, original_question_id, question_no, prompt_at_issue, opened_at, truth_value, answer_state, is_correct, stress_delta, answered_at) VALUES
    (35001, 31037, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35002, 31037, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35003, 31037, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35004, 31038, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35005, 31038, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35006, 31038, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35007, 31039, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35008, 31039, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35009, 31039, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35010, 31040, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35011, 31040, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35012, 31040, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35013, 31041, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35014, 31041, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35015, 31041, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35016, 31042, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35017, 31042, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35018, 31042, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35019, 31043, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35020, 31043, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35021, 31043, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35022, 31044, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35023, 31044, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35024, 31044, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35025, 31045, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35026, 31045, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35027, 31045, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35028, 31046, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35029, 31046, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35030, 31046, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35031, 31047, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35032, 31047, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35033, 31047, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35034, 31048, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35035, 31048, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35036, 31048, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35037, 31049, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35038, 31049, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35039, 31049, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35040, 31050, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35041, 31050, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35042, 31050, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35043, 31051, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35044, 31051, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35045, 31051, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35046, 31052, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35047, 31052, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35048, 31052, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35049, 31053, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35050, 31053, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35051, 31053, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35052, 31054, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35053, 31054, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35054, 31054, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35055, 31055, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35056, 31055, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35057, 31055, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35058, 31056, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35059, 31056, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35060, 31056, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35061, 31057, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35062, 31057, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35063, 31057, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35064, 31058, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35065, 31058, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35066, 31058, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35067, 31059, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35068, 31059, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35069, 31059, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35070, 31060, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35071, 31060, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35072, 31060, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35073, 31061, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35074, 31061, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35075, 31061, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35076, 31062, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35077, 31062, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35078, 31062, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35079, 31063, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35080, 31063, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35081, 31063, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35082, 31064, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35083, 31064, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35084, 31064, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35085, 31065, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35086, 31065, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35087, 31065, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35088, 31066, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35089, 31066, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35090, 31066, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35091, 31067, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35092, 31067, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35093, 31067, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35094, 31068, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35095, 31068, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35096, 31068, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35097, 31069, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35098, 31069, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35099, 31069, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35100, 31070, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35101, 31070, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35102, 31070, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35103, 31071, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35104, 31071, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35105, 31071, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35106, 31072, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35107, 31072, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35108, 31072, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35109, 31073, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35110, 31073, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35111, 31073, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35112, 31074, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35113, 31074, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35114, 31074, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35115, 31075, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35116, 31075, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35117, 31075, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35118, 31076, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35119, 31076, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35120, 31076, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35121, 31077, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35122, 31077, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35123, 31077, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35124, 31078, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35125, 31078, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35126, 31078, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35127, 31079, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35128, 31079, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35129, 31079, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35130, 31080, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35131, 31080, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35132, 31080, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35133, 31081, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35134, 31081, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35135, 31081, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35136, 31082, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35137, 31082, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35138, 31082, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35139, 31083, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35140, 31083, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35141, 31083, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35142, 31084, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35143, 31084, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35144, 31084, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35145, 31085, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35146, 31085, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35147, 31085, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35148, 31086, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35149, 31086, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35150, 31086, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35151, 31087, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35152, 31087, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35153, 31087, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35154, 31088, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35155, 31088, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35156, 31088, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35157, 31089, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35158, 31089, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35159, 31089, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35160, 31090, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35161, 31090, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35162, 31090, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35163, 31091, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35164, 31091, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35165, 31091, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35166, 31092, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35167, 31092, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35168, 31092, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35169, 31093, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35170, 31093, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35171, 31093, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35172, 31094, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35173, 31094, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35174, 31094, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35175, 31095, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35176, 31095, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35177, 31095, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35178, 31096, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35179, 31096, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35180, 31096, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35181, 31097, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35182, 31097, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35183, 31097, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35184, 31098, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35185, 31098, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35186, 31098, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35187, 31099, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35188, 31099, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35189, 31099, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35190, 31100, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35191, 31100, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35192, 31100, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35193, 31101, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35194, 31101, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35195, 31101, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35196, 31102, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35197, 31102, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35198, 31102, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35199, 31103, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35200, 31103, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35201, 31103, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35202, 31104, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35203, 31104, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35204, 31104, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35205, 31105, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35206, 31105, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35207, 31105, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35208, 31106, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35209, 31106, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35210, 31106, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35211, 31107, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35212, 31107, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35213, 31107, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35214, 31108, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35215, 31108, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35216, 31108, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35217, 31109, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35218, 31109, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35219, 31109, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35220, 31110, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35221, 31110, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35222, 31110, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35223, 31111, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35224, 31111, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35225, 31111, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35226, 31112, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35227, 31112, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35228, 31112, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35229, 31113, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35230, 31113, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35231, 31113, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35232, 31114, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35233, 31114, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35234, 31114, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35235, 31115, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35236, 31115, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35237, 31115, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35238, 31116, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35239, 31116, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35240, 31116, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35241, 31117, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35242, 31117, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35243, 31117, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35244, 31118, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35245, 31118, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35246, 31118, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35247, 31119, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35248, 31119, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35249, 31119, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35250, 31120, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35251, 31120, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35252, 31120, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35253, 31121, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35254, 31121, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35255, 31121, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35256, 31122, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35257, 31122, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35258, 31122, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35259, 31123, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35260, 31123, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35261, 31123, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35262, 31124, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35263, 31124, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35264, 31124, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35265, 31125, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35266, 31125, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35267, 31125, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35268, 31126, 2601, 1, '기본키는 행을 고유하게 식별한다', CURRENT_TIMESTAMP - interval '3 days', TRUE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35269, 31126, 2604, 2, '외래키는 참조 대상이 없어도 항상 유효하다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', TRUE, 0, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds'),
    (35270, 31126, 2607, 3, '고유키는 중복 값을 제한한다', CURRENT_TIMESTAMP - interval '3 days', FALSE, 'SUBMITTED', FALSE, 20, CURRENT_TIMESTAMP - interval '3 days' + interval '4 seconds');

INSERT INTO tbl_festival (festival_id, daughter_id, game_year, event_kind, festival_state, content_state) VALUES
    (32037, 2207, 1, NULL, 'SKIPPED', NULL),
    (32038, 2207, 2, NULL, 'SKIPPED', NULL),
    (32039, 2207, 3, NULL, 'SKIPPED', NULL),
    (32040, 2207, 4, NULL, 'SKIPPED', NULL),
    (32041, 2207, 5, NULL, 'SKIPPED', NULL),
    (32042, 2207, 6, NULL, 'SKIPPED', NULL),
    (32043, 2208, 1, NULL, 'SKIPPED', NULL),
    (32044, 2208, 2, NULL, 'SKIPPED', NULL),
    (32045, 2208, 3, NULL, 'SKIPPED', NULL),
    (32046, 2208, 4, NULL, 'SKIPPED', NULL),
    (32047, 2208, 5, NULL, 'SKIPPED', NULL),
    (32048, 2208, 6, NULL, 'SKIPPED', NULL),
    (32049, 2209, 1, NULL, 'SKIPPED', NULL),
    (32050, 2209, 2, NULL, 'SKIPPED', NULL),
    (32051, 2209, 3, NULL, 'SKIPPED', NULL),
    (32052, 2209, 4, NULL, 'SKIPPED', NULL),
    (32053, 2209, 5, NULL, 'SKIPPED', NULL),
    (32054, 2209, 6, NULL, 'SKIPPED', NULL),
    (32055, 2210, 1, NULL, 'SKIPPED', NULL),
    (32056, 2210, 2, NULL, 'SKIPPED', NULL),
    (32057, 2210, 3, NULL, 'SKIPPED', NULL),
    (32058, 2210, 4, NULL, 'SKIPPED', NULL),
    (32059, 2210, 5, NULL, 'SKIPPED', NULL),
    (32060, 2210, 6, NULL, 'SKIPPED', NULL);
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

INSERT INTO tbl_emotion_assessment (emotion_assessment_id, daughter_id, emotion_code, game_year, game_month) VALUES
    (6101, 2101, 'HAPPY', 3, 2),
    (6102, 2102, 'NEUTRAL', 1, 3),
    (6103, 2103, 'NEUTRAL', 5, 1),
    (6104, 2104, 'NEUTRAL', 1, 1),
    (6106, 2106, 'NEUTRAL', 1, 1),
    (6107, 2107, 'NEUTRAL', 1, 1);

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

-- 필요한 대규모 경계값 검증은 별도 격리 테스트 환경에서 진행합니다.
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



SET LOCAL search_path TO public;

INSERT INTO tbl_member (member_id, email, nickname, joined_at, terms_agreed_at, privacy_agreed_at, free_hint_next_reset_at, first_ending_at, gold_balance) VALUES
    (1201, 'ending.demon@example.test', 'demon', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP + interval '24 hours', NULL, 1000),
    (1202, 'ending.queen@example.test', 'queen', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP + interval '24 hours', NULL, 1000),
    (1203, 'ending.mage@example.test', 'mage', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP + interval '24 hours', NULL, 1000),
    (1204, 'ending.chancellor@example.test', 'chancellor', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP + interval '24 hours', NULL, 1000),
    (1205, 'ending.judge@example.test', 'judge', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP + interval '24 hours', NULL, 2800),
    (1206, 'ending.knight@example.test', 'knight', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP + interval '24 hours', NULL, 1000),
    (1211, 'ending.lockedqueen@example.test', 'lockedqueen', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP + interval '24 hours', NULL, 1000),
    (1212, 'ending.ended_paid@example.test', 'ended_paid', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP - interval '40 days', CURRENT_TIMESTAMP + interval '24 hours', CURRENT_TIMESTAMP - interval '2 days', 1000);

INSERT INTO tbl_member_auth(member_id,password_hash,login_provider) SELECT member_id,crypt('Usertest!123',gen_salt('bf',10)),'EMAIL' FROM tbl_member WHERE member_id IN (1201,1202,1203,1204,1205,1206,1211,1212);

INSERT INTO tbl_subscription_period (member_id, starts_at, ends_at) VALUES
    (1201, CURRENT_TIMESTAMP - interval '5 days', CURRENT_TIMESTAMP + interval '25 days'),
    (1202, CURRENT_TIMESTAMP - interval '5 days', CURRENT_TIMESTAMP + interval '25 days'),
    (1203, CURRENT_TIMESTAMP - interval '5 days', CURRENT_TIMESTAMP + interval '25 days'),
    (1204, CURRENT_TIMESTAMP - interval '5 days', CURRENT_TIMESTAMP + interval '25 days'),
    (1205, CURRENT_TIMESTAMP - interval '5 days', CURRENT_TIMESTAMP + interval '25 days'),
    (1206, CURRENT_TIMESTAMP - interval '5 days', CURRENT_TIMESTAMP + interval '25 days'),
    (1212, CURRENT_TIMESTAMP - interval '31 days', CURRENT_TIMESTAMP - interval '1 day');

INSERT INTO tbl_daughter (daughter_id, member_id, daughter_name, birth_month, birth_day, lifecycle_state, current_game_year, current_game_month, affection, stress, knowledge, logic, agility, sensitivity) VALUES
    (2201, 1201, '하늘', 9, 10, 'RAISING', 6, 12, 15, 195, 110, 50, 20, 20),
    (2202, 1202, '하늘', 9, 10, 'RAISING', 6, 12, 80, 20, 160, 160, 160, 160),
    (2203, 1203, '하늘', 9, 10, 'RAISING', 6, 12, 55, 40, 180, 120, 50, 40),
    (2204, 1204, '하늘', 9, 10, 'RAISING', 6, 12, 72, 40, 135, 150, 60, 50),
    (2205, 1205, '하늘', 9, 10, 'RAISING', 6, 12, 55, 50, 80, 160, 120, 40),
    (2206, 1206, '하늘', 9, 10, 'RAISING', 6, 12, 55, 90, 45, 50, 175, 40),
    (2211, 1211, '하늘', 9, 10, 'RAISING', 6, 12, 80, 20, 160, 160, 160, 180),
    (2212, 1212, '하늘', 9, 10, 'ENDED', 6, 12, 80, 5, 160, 160, 160, 160);

INSERT INTO tbl_emotion_assessment (emotion_assessment_id, daughter_id, emotion_code, assessed_at, game_year, game_month) VALUES
    (6201, 2201, 'DEPRESSED', CURRENT_TIMESTAMP - interval '1 hour', 6, 11),
    (6202, 2202, 'HAPPY', CURRENT_TIMESTAMP - interval '1 hour', 6, 11),
    (6203, 2203, 'NEUTRAL', CURRENT_TIMESTAMP - interval '1 hour', 6, 11),
    (6204, 2204, 'HAPPY', CURRENT_TIMESTAMP - interval '1 hour', 6, 11),
    (6205, 2205, 'NEUTRAL', CURRENT_TIMESTAMP - interval '1 hour', 6, 11),
    (6206, 2206, 'NEUTRAL', CURRENT_TIMESTAMP - interval '1 hour', 6, 11),
    (6211, 2211, 'HAPPY', CURRENT_TIMESTAMP - interval '1 hour', 6, 11),
    (6212, 2212, 'HAPPY', CURRENT_TIMESTAMP - interval '1 hour', 6, 11);

INSERT INTO tbl_member_material (material_id, member_id, source_id, material_name) VALUES
    (3201, 1201, 2001, 'db-basics.txt'),
    (3202, 1202, 2001, 'db-basics.txt'),
    (3203, 1203, 2001, 'db-basics.txt'),
    (3204, 1204, 2001, 'db-basics.txt'),
    (3205, 1205, 2001, 'db-basics.txt'),
    (3206, 1206, 2001, 'db-basics.txt'),
    (3211, 1211, 2001, 'db-basics.txt'),
    (3212, 1212, 2001, 'db-basics.txt');

INSERT INTO tbl_subject_progress (progress_id, material_id, current_subtopic_id) VALUES
    (4201, 3201, 2101),
    (4202, 3202, 2101),
    (4203, 3203, 2101),
    (4204, 3204, 2101),
    (4205, 3205, 2101),
    (4206, 3206, 2101),
    (4211, 3211, 2101),
    (4212, 3212, 2101);

INSERT INTO tbl_chapter_unlock (progress_id, subtopic_id, flashcard_reward_granted) VALUES
    (4201, 2101, TRUE),
    (4202, 2101, TRUE),
    (4203, 2101, TRUE),
    (4204, 2101, TRUE),
    (4205, 2101, TRUE),
    (4206, 2101, TRUE),
    (4211, 2101, TRUE),
    (4212, 2101, TRUE);

INSERT INTO tbl_month_plan (month_plan_id, daughter_id, game_year, game_month, plan_state) VALUES
    (30001, 2201, 1, 10, 'COMPLETED'),
    (30002, 2201, 2, 10, 'COMPLETED'),
    (30003, 2201, 3, 10, 'COMPLETED'),
    (30004, 2201, 4, 10, 'COMPLETED'),
    (30005, 2201, 5, 10, 'COMPLETED'),
    (30006, 2201, 6, 10, 'COMPLETED'),
    (30007, 2201, 6, 12, 'IN_PROGRESS'),
    (30008, 2202, 1, 10, 'COMPLETED'),
    (30009, 2202, 2, 10, 'COMPLETED'),
    (30010, 2202, 3, 10, 'COMPLETED'),
    (30011, 2202, 4, 10, 'COMPLETED'),
    (30012, 2202, 5, 10, 'COMPLETED'),
    (30013, 2202, 6, 10, 'COMPLETED'),
    (30014, 2202, 6, 12, 'IN_PROGRESS'),
    (30015, 2203, 1, 10, 'COMPLETED'),
    (30016, 2203, 2, 10, 'COMPLETED'),
    (30017, 2203, 3, 10, 'COMPLETED'),
    (30018, 2203, 4, 10, 'COMPLETED'),
    (30019, 2203, 5, 10, 'COMPLETED'),
    (30020, 2203, 6, 10, 'COMPLETED'),
    (30021, 2203, 6, 12, 'IN_PROGRESS'),
    (30022, 2204, 1, 10, 'COMPLETED'),
    (30023, 2204, 2, 10, 'COMPLETED'),
    (30024, 2204, 3, 10, 'COMPLETED'),
    (30025, 2204, 4, 10, 'COMPLETED'),
    (30026, 2204, 5, 10, 'COMPLETED'),
    (30027, 2204, 6, 10, 'COMPLETED'),
    (30028, 2204, 6, 12, 'IN_PROGRESS'),
    (30029, 2205, 1, 10, 'COMPLETED'),
    (30030, 2205, 2, 10, 'COMPLETED'),
    (30031, 2205, 3, 10, 'COMPLETED'),
    (30032, 2205, 4, 10, 'COMPLETED'),
    (30033, 2205, 5, 10, 'COMPLETED'),
    (30034, 2205, 6, 10, 'COMPLETED'),
    (30035, 2205, 6, 12, 'IN_PROGRESS'),
    (30036, 2206, 1, 10, 'COMPLETED'),
    (30037, 2206, 2, 10, 'COMPLETED'),
    (30038, 2206, 3, 10, 'COMPLETED'),
    (30039, 2206, 4, 10, 'COMPLETED'),
    (30040, 2206, 5, 10, 'COMPLETED'),
    (30041, 2206, 6, 10, 'COMPLETED'),
    (30042, 2206, 6, 12, 'IN_PROGRESS'),
    (30071, 2211, 1, 10, 'COMPLETED'),
    (30072, 2211, 2, 10, 'COMPLETED'),
    (30073, 2211, 3, 10, 'COMPLETED'),
    (30074, 2211, 4, 10, 'COMPLETED'),
    (30075, 2211, 5, 10, 'COMPLETED'),
    (30076, 2211, 6, 10, 'COMPLETED'),
    (30077, 2211, 6, 12, 'IN_PROGRESS'),
    (30078, 2212, 1, 10, 'COMPLETED'),
    (30079, 2212, 2, 10, 'COMPLETED'),
    (30080, 2212, 3, 10, 'COMPLETED'),
    (30081, 2212, 4, 10, 'COMPLETED'),
    (30082, 2212, 5, 10, 'COMPLETED'),
    (30083, 2212, 6, 10, 'COMPLETED'),
    (30084, 2212, 6, 12, 'COMPLETED');

INSERT INTO tbl_action_slot (slot_id, month_plan_id, slot_no, activity_type, progress_id, subtopic_id, status_code, initial_stress, start_emotion_id) VALUES
    (31001, 30007, 1, 'REST', NULL, NULL, 'COMPLETED', 195, 6201),
    (31002, 30007, 2, 'REST', NULL, NULL, 'COMPLETED', 195, 6201),
    (31003, 30007, 3, 'REST', NULL, NULL, 'NOT_STARTED', NULL, NULL),
    (31004, 30014, 1, 'REST', NULL, NULL, 'COMPLETED', 20, 6202),
    (31005, 30014, 2, 'REST', NULL, NULL, 'COMPLETED', 20, 6202),
    (31006, 30014, 3, 'REST', NULL, NULL, 'NOT_STARTED', NULL, NULL),
    (31007, 30021, 1, 'REST', NULL, NULL, 'COMPLETED', 40, 6203),
    (31008, 30021, 2, 'REST', NULL, NULL, 'COMPLETED', 40, 6203),
    (31009, 30021, 3, 'REST', NULL, NULL, 'NOT_STARTED', NULL, NULL),
    (31010, 30028, 1, 'REST', NULL, NULL, 'COMPLETED', 40, 6204),
    (31011, 30028, 2, 'REST', NULL, NULL, 'COMPLETED', 40, 6204),
    (31012, 30028, 3, 'REST', NULL, NULL, 'NOT_STARTED', NULL, NULL),
    (31013, 30035, 1, 'REST', NULL, NULL, 'COMPLETED', 50, 6205),
    (31014, 30035, 2, 'REST', NULL, NULL, 'COMPLETED', 50, 6205),
    (31015, 30035, 3, 'REST', NULL, NULL, 'NOT_STARTED', NULL, NULL),
    (31016, 30042, 1, 'REST', NULL, NULL, 'COMPLETED', 90, 6206),
    (31017, 30042, 2, 'REST', NULL, NULL, 'COMPLETED', 90, 6206),
    (31018, 30042, 3, 'REST', NULL, NULL, 'NOT_STARTED', NULL, NULL),
    (31031, 30077, 1, 'REST', NULL, NULL, 'COMPLETED', 20, 6211),
    (31032, 30077, 2, 'REST', NULL, NULL, 'COMPLETED', 20, 6211),
    (31033, 30077, 3, 'REST', NULL, NULL, 'NOT_STARTED', NULL, NULL),
    (31034, 30084, 1, 'REST', NULL, NULL, 'COMPLETED', 5, 6212),
    (31035, 30084, 2, 'REST', NULL, NULL, 'COMPLETED', 5, 6212),
    (31036, 30084, 3, 'REST', NULL, NULL, 'COMPLETED', 5, 6212);

INSERT INTO tbl_action_result (slot_id, knowledge_delta, logic_delta, agility_delta, sensitivity_delta, stress_delta, affection_delta, gold_earned, applied_at) VALUES
    (31001, 0, 0, 0, 0, 0, 0, 0, CURRENT_TIMESTAMP - interval '1 hour'),
    (31002, 0, 0, 0, 0, 0, 0, 0, CURRENT_TIMESTAMP - interval '1 hour'),
    (31004, 0, 0, 0, 0, 0, 0, 0, CURRENT_TIMESTAMP - interval '1 hour'),
    (31005, 0, 0, 0, 0, 0, 0, 0, CURRENT_TIMESTAMP - interval '1 hour'),
    (31007, 0, 0, 0, 0, 0, 0, 0, CURRENT_TIMESTAMP - interval '1 hour'),
    (31008, 0, 0, 0, 0, 0, 0, 0, CURRENT_TIMESTAMP - interval '1 hour'),
    (31010, 0, 0, 0, 0, 0, 0, 0, CURRENT_TIMESTAMP - interval '1 hour'),
    (31011, 0, 0, 0, 0, 0, 0, 0, CURRENT_TIMESTAMP - interval '1 hour'),
    (31013, 0, 0, 0, 0, 0, 0, 0, CURRENT_TIMESTAMP - interval '1 hour'),
    (31014, 0, 0, 0, 0, 0, 0, 0, CURRENT_TIMESTAMP - interval '1 hour'),
    (31016, 0, 0, 0, 0, 0, 0, 0, CURRENT_TIMESTAMP - interval '1 hour'),
    (31017, 0, 0, 0, 0, 0, 0, 0, CURRENT_TIMESTAMP - interval '1 hour'),
    (31031, 0, 0, 0, 0, 0, 0, 0, CURRENT_TIMESTAMP - interval '1 hour'),
    (31032, 0, 0, 0, 0, 0, 0, 0, CURRENT_TIMESTAMP - interval '1 hour'),
    (31034, 0, 0, 0, 0, 0, 0, 0, CURRENT_TIMESTAMP - interval '1 hour'),
    (31035, 0, 0, 0, 0, 0, 0, 0, CURRENT_TIMESTAMP - interval '1 hour'),
    (31036, 0, 0, 0, 0, 0, 0, 0, CURRENT_TIMESTAMP - interval '1 hour');

INSERT INTO tbl_festival (festival_id, daughter_id, game_year, event_kind, festival_state, content_state) VALUES
    (32001, 2201, 1, NULL, 'SKIPPED', NULL),
    (32002, 2201, 2, NULL, 'SKIPPED', NULL),
    (32003, 2201, 3, NULL, 'SKIPPED', NULL),
    (32004, 2201, 4, NULL, 'SKIPPED', NULL),
    (32005, 2201, 5, NULL, 'SKIPPED', NULL),
    (32006, 2201, 6, NULL, 'SKIPPED', NULL),
    (32007, 2202, 1, NULL, 'SKIPPED', NULL),
    (32008, 2202, 2, NULL, 'SKIPPED', NULL),
    (32009, 2202, 3, NULL, 'SKIPPED', NULL),
    (32010, 2202, 4, NULL, 'SKIPPED', NULL),
    (32011, 2202, 5, NULL, 'SKIPPED', NULL),
    (32012, 2202, 6, NULL, 'SKIPPED', NULL),
    (32013, 2203, 1, NULL, 'SKIPPED', NULL),
    (32014, 2203, 2, NULL, 'SKIPPED', NULL),
    (32015, 2203, 3, NULL, 'SKIPPED', NULL),
    (32016, 2203, 4, NULL, 'SKIPPED', NULL),
    (32017, 2203, 5, NULL, 'SKIPPED', NULL),
    (32018, 2203, 6, NULL, 'SKIPPED', NULL),
    (32019, 2204, 1, NULL, 'SKIPPED', NULL),
    (32020, 2204, 2, NULL, 'SKIPPED', NULL),
    (32021, 2204, 3, NULL, 'SKIPPED', NULL),
    (32022, 2204, 4, NULL, 'SKIPPED', NULL),
    (32023, 2204, 5, NULL, 'SKIPPED', NULL),
    (32024, 2204, 6, NULL, 'SKIPPED', NULL),
    (32025, 2205, 1, 'PINPOINT', 'COMPLETED', 'COMPLETED'),
    (32026, 2205, 2, 'PINPOINT', 'COMPLETED', 'COMPLETED'),
    (32027, 2205, 3, 'PINPOINT', 'COMPLETED', 'COMPLETED'),
    (32028, 2205, 4, 'PINPOINT', 'COMPLETED', 'COMPLETED'),
    (32029, 2205, 5, NULL, 'SKIPPED', NULL),
    (32030, 2205, 6, NULL, 'SKIPPED', NULL),
    (32031, 2206, 1, NULL, 'SKIPPED', NULL),
    (32032, 2206, 2, NULL, 'SKIPPED', NULL),
    (32033, 2206, 3, NULL, 'SKIPPED', NULL),
    (32034, 2206, 4, NULL, 'SKIPPED', NULL),
    (32035, 2206, 5, NULL, 'SKIPPED', NULL),
    (32036, 2206, 6, NULL, 'SKIPPED', NULL),
    (32061, 2211, 1, NULL, 'SKIPPED', NULL),
    (32062, 2211, 2, NULL, 'SKIPPED', NULL),
    (32063, 2211, 3, NULL, 'SKIPPED', NULL),
    (32064, 2211, 4, NULL, 'SKIPPED', NULL),
    (32065, 2211, 5, NULL, 'SKIPPED', NULL),
    (32066, 2211, 6, NULL, 'SKIPPED', NULL),
    (32067, 2212, 1, NULL, 'SKIPPED', NULL),
    (32068, 2212, 2, NULL, 'SKIPPED', NULL),
    (32069, 2212, 3, NULL, 'SKIPPED', NULL),
    (32070, 2212, 4, NULL, 'SKIPPED', NULL),
    (32071, 2212, 5, NULL, 'SKIPPED', NULL),
    (32072, 2212, 6, NULL, 'SKIPPED', NULL);

INSERT INTO tbl_festival_entrant (entrant_id, festival_id, opponent_id, seed_no) VALUES
    (33001, 32025, NULL, 1),
    (33002, 32025, 1, 2),
    (33003, 32025, 2, 3),
    (33004, 32025, 3, 4),
    (33005, 32025, 4, 5),
    (33006, 32025, 5, 6),
    (33007, 32025, 6, 7),
    (33008, 32025, 7, 8),
    (33009, 32026, NULL, 1),
    (33010, 32026, 1, 2),
    (33011, 32026, 2, 3),
    (33012, 32026, 3, 4),
    (33013, 32026, 4, 5),
    (33014, 32026, 5, 6),
    (33015, 32026, 6, 7),
    (33016, 32026, 7, 8),
    (33017, 32027, NULL, 1),
    (33018, 32027, 1, 2),
    (33019, 32027, 2, 3),
    (33020, 32027, 3, 4),
    (33021, 32027, 4, 5),
    (33022, 32027, 5, 6),
    (33023, 32027, 6, 7),
    (33024, 32027, 7, 8),
    (33025, 32028, NULL, 1),
    (33026, 32028, 1, 2),
    (33027, 32028, 2, 3),
    (33028, 32028, 3, 4),
    (33029, 32028, 4, 5),
    (33030, 32028, 5, 6),
    (33031, 32028, 6, 7),
    (33032, 32028, 7, 8);

INSERT INTO tbl_festival_match (match_id, festival_id, bracket_round, position_no, match_state) VALUES
    (34001, 32025, 'QUARTERFINAL', 1, 'COMPLETED'),
    (34002, 32025, 'QUARTERFINAL', 2, 'COMPLETED'),
    (34003, 32025, 'QUARTERFINAL', 3, 'COMPLETED'),
    (34004, 32025, 'QUARTERFINAL', 4, 'COMPLETED'),
    (34005, 32025, 'SEMIFINAL', 1, 'COMPLETED'),
    (34006, 32025, 'SEMIFINAL', 2, 'COMPLETED'),
    (34007, 32025, 'FINAL', 1, 'COMPLETED'),
    (34008, 32026, 'QUARTERFINAL', 1, 'COMPLETED'),
    (34009, 32026, 'QUARTERFINAL', 2, 'COMPLETED'),
    (34010, 32026, 'QUARTERFINAL', 3, 'COMPLETED'),
    (34011, 32026, 'QUARTERFINAL', 4, 'COMPLETED'),
    (34012, 32026, 'SEMIFINAL', 1, 'COMPLETED'),
    (34013, 32026, 'SEMIFINAL', 2, 'COMPLETED'),
    (34014, 32026, 'FINAL', 1, 'COMPLETED'),
    (34015, 32027, 'QUARTERFINAL', 1, 'COMPLETED'),
    (34016, 32027, 'QUARTERFINAL', 2, 'COMPLETED'),
    (34017, 32027, 'QUARTERFINAL', 3, 'COMPLETED'),
    (34018, 32027, 'QUARTERFINAL', 4, 'COMPLETED'),
    (34019, 32027, 'SEMIFINAL', 1, 'COMPLETED'),
    (34020, 32027, 'SEMIFINAL', 2, 'COMPLETED'),
    (34021, 32027, 'FINAL', 1, 'COMPLETED'),
    (34022, 32028, 'QUARTERFINAL', 1, 'COMPLETED'),
    (34023, 32028, 'QUARTERFINAL', 2, 'COMPLETED'),
    (34024, 32028, 'QUARTERFINAL', 3, 'COMPLETED'),
    (34025, 32028, 'QUARTERFINAL', 4, 'COMPLETED'),
    (34026, 32028, 'SEMIFINAL', 1, 'COMPLETED'),
    (34027, 32028, 'SEMIFINAL', 2, 'COMPLETED'),
    (34028, 32028, 'FINAL', 1, 'COMPLETED');

INSERT INTO tbl_festival_match_side (match_id, entrant_id, side_no, final_score, side_result) VALUES
    (34001, 33001, 1, 2, 'WIN'),
    (34001, 33002, 2, 0, 'LOSE'),
    (34002, 33003, 1, NULL, 'WIN'),
    (34002, 33004, 2, NULL, 'LOSE'),
    (34003, 33005, 1, NULL, 'WIN'),
    (34003, 33006, 2, NULL, 'LOSE'),
    (34004, 33007, 1, NULL, 'WIN'),
    (34004, 33008, 2, NULL, 'LOSE'),
    (34005, 33001, 1, 2, 'WIN'),
    (34005, 33003, 2, 1, 'LOSE'),
    (34006, 33005, 1, NULL, 'WIN'),
    (34006, 33007, 2, NULL, 'LOSE'),
    (34007, 33001, 1, 1, 'LOSE'),
    (34007, 33005, 2, 2, 'WIN'),
    (34008, 33009, 1, 2, 'WIN'),
    (34008, 33010, 2, 0, 'LOSE'),
    (34009, 33011, 1, NULL, 'WIN'),
    (34009, 33012, 2, NULL, 'LOSE'),
    (34010, 33013, 1, NULL, 'WIN'),
    (34010, 33014, 2, NULL, 'LOSE'),
    (34011, 33015, 1, NULL, 'WIN'),
    (34011, 33016, 2, NULL, 'LOSE'),
    (34012, 33009, 1, 2, 'WIN'),
    (34012, 33011, 2, 1, 'LOSE'),
    (34013, 33013, 1, NULL, 'WIN'),
    (34013, 33015, 2, NULL, 'LOSE'),
    (34014, 33009, 1, 1, 'LOSE'),
    (34014, 33013, 2, 2, 'WIN'),
    (34015, 33017, 1, 2, 'WIN'),
    (34015, 33018, 2, 0, 'LOSE'),
    (34016, 33019, 1, NULL, 'WIN'),
    (34016, 33020, 2, NULL, 'LOSE'),
    (34017, 33021, 1, NULL, 'WIN'),
    (34017, 33022, 2, NULL, 'LOSE'),
    (34018, 33023, 1, NULL, 'WIN'),
    (34018, 33024, 2, NULL, 'LOSE'),
    (34019, 33017, 1, 2, 'WIN'),
    (34019, 33019, 2, 1, 'LOSE'),
    (34020, 33021, 1, NULL, 'WIN'),
    (34020, 33023, 2, NULL, 'LOSE'),
    (34021, 33017, 1, 1, 'LOSE'),
    (34021, 33021, 2, 2, 'WIN'),
    (34022, 33025, 1, 2, 'WIN'),
    (34022, 33026, 2, 0, 'LOSE'),
    (34023, 33027, 1, NULL, 'WIN'),
    (34023, 33028, 2, NULL, 'LOSE'),
    (34024, 33029, 1, NULL, 'WIN'),
    (34024, 33030, 2, NULL, 'LOSE'),
    (34025, 33031, 1, NULL, 'WIN'),
    (34025, 33032, 2, NULL, 'LOSE'),
    (34026, 33025, 1, 2, 'WIN'),
    (34026, 33027, 2, 1, 'LOSE'),
    (34027, 33029, 1, NULL, 'WIN'),
    (34027, 33031, 2, NULL, 'LOSE'),
    (34028, 33025, 1, 1, 'LOSE'),
    (34028, 33029, 2, 2, 'WIN');

INSERT INTO tbl_festival_result (festival_id, rank_rule_id, finalized_at, granted_gold, granted_stat_delta, rewarded_at) VALUES
    (32025, 2, CURRENT_TIMESTAMP - interval '2 days', 450, 2, CURRENT_TIMESTAMP - interval '2 days'),
    (32026, 2, CURRENT_TIMESTAMP - interval '2 days', 450, 2, CURRENT_TIMESTAMP - interval '2 days'),
    (32027, 2, CURRENT_TIMESTAMP - interval '2 days', 450, 2, CURRENT_TIMESTAMP - interval '2 days'),
    (32028, 2, CURRENT_TIMESTAMP - interval '2 days', 450, 2, CURRENT_TIMESTAMP - interval '2 days');

INSERT INTO tbl_daughter_ending (daughter_id, granted_ending_id, locked_ending_id, subscription_at_judgment, judged_at) VALUES
    (2212, 2, NULL, 'PAID', CURRENT_TIMESTAMP - interval '2 days');
-- END-003: 여왕 판정 직전 유료 회원은 완료 과목 1개와 미완료 과목 1개 보유.
INSERT INTO tbl_member_material(material_id,member_id,source_id,material_name)
VALUES (3292,1202,2002,'인덱스 기초');
INSERT INTO tbl_subject_progress(progress_id,material_id,current_subtopic_id,completed_at)
VALUES (4292,3292,2104,CURRENT_TIMESTAMP - interval '1 day');
INSERT INTO tbl_chapter_unlock(progress_id,subtopic_id,flashcard_reward_granted)
VALUES (4292,2104,true);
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


-- 상점 노출 경계: 이미 만료된 상품 1개와 아직 공개되지 않은 상품 1개.
INSERT INTO tbl_shop_offer(offer_id,item_id,shop_code,currency_code,offered_price,visible_from,visible_until)
VALUES (14,1,'RANDOM','GOLD',150,date_trunc('month',CURRENT_TIMESTAMP)-interval '1 month',date_trunc('month',CURRENT_TIMESTAMP)),
       (15,2,'RANDOM','GOLD',150,date_trunc('month',CURRENT_TIMESTAMP)+interval '1 month',date_trunc('month',CURRENT_TIMESTAMP)+interval '2 months');
SELECT setval(pg_get_serial_sequence('tbl_shop_offer','offer_id'),MAX(offer_id),true) FROM tbl_shop_offer;

-- 선택된 회원의 데이터만 남깁니다. 전체 시나리오의 원본을 하나의 트랜잭션에서 준비합니다.
DO $$
DECLARE
    chosen BIGINT[] := string_to_array(current_setting('dev_seed.members'), ',')::BIGINT[];
BEGIN
    IF cardinality(chosen) <> 8
       OR chosen[1] <> 1001
       OR NOT (chosen[2] = ANY(ARRAY[1002,1003,1012]))
       OR NOT (chosen[3] = ANY(ARRAY[1004,1008,1009,1010,1014,1015]))
       OR NOT (chosen[4] = ANY(ARRAY[1005,1006,1007,1011,1013]))
       OR NOT (chosen[5] = ANY(ARRAY[1201,1202,1203,1204,1205,1206,1207,1208,1209,1210,1211,1212]))
       OR NOT (chosen[6] = ANY(ARRAY[1101,1103,1104]))
       OR chosen[7] <> 1102
       OR NOT (chosen[8] = ANY(ARRAY[1105,1106,1107]))
       OR EXISTS (SELECT 1 FROM unnest(chosen) AS fixture_id WHERE fixture_id IS NULL)
       OR (SELECT COUNT(*) FROM tbl_member WHERE member_id = ANY(chosen)) <> 8 THEN
        RAISE EXCEPTION '잘못된 시나리오 번호입니다. 더미데이터 가이드의 슬롯별 번호를 확인하세요.';
    END IF;

    -- 학습 계획을 먼저 제거해 소주제 진도와 감정 상태의 교차 참조 검사를 보호합니다.
    DELETE FROM tbl_month_plan p USING tbl_daughter d
    WHERE p.daughter_id=d.daughter_id AND NOT (d.member_id = ANY(chosen));
    DELETE FROM tbl_member WHERE NOT (member_id = ANY(chosen));
    UPDATE tbl_member AS m
    SET email = CASE WHEN a.login_provider = 'EMAIL' THEN 'user' || s.slot || '@example.test' ELSE NULL END,
        nickname = 'user' || s.slot
    FROM unnest(chosen) WITH ORDINALITY AS s(fixture_id, slot)
    JOIN tbl_member_auth AS a ON a.member_id=s.fixture_id
    WHERE m.member_id=s.fixture_id;

    -- 같은 계정으로 구독 제한과 골드 부족을 확인할 수 있는 테스트 잔액.
    UPDATE tbl_member SET gold_balance=100 WHERE member_id=chosen[7];
    -- 계정 수를 줄여도 공동 1위·일반 순위·0점·미집계는 모두 남깁니다.
    DELETE FROM tbl_ranking_entry WHERE ranking_group_id=23001;
    INSERT INTO tbl_ranking_entry(ranking_group_id,ranking_month,member_id,published_score)
    SELECT g.ranking_group_id,g.ranking_month,v.member_id,v.score
    FROM tbl_ranking_group g CROSS JOIN (VALUES
        (chosen[6],950),(chosen[7],950),(chosen[2],800),(chosen[8],0),(chosen[3],NULL::INTEGER)
    ) v(member_id,score) WHERE g.ranking_group_id=23001;

END $$;

-- 독립적인 로컬 디버그 관리자. 권한은 DEV_ADMIN_EMAILS 설정에서 부여합니다.
INSERT INTO tbl_member(member_id,email,nickname,terms_agreed_at,privacy_agreed_at,free_hint_next_reset_at,last_login_at)
VALUES (1900,'admin@example.test','admin',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP+interval '24 hours',CURRENT_TIMESTAMP);
INSERT INTO tbl_member_auth(member_id,password_hash,login_provider)
VALUES (1900,crypt('Admintest!123',gen_salt('bf',10)),'EMAIL');
INSERT INTO tbl_daughter(daughter_id,member_id,daughter_name,birth_month,birth_day,lifecycle_state)
VALUES (2900,1900,'시연',3,15,'RAISING');
INSERT INTO tbl_emotion_assessment (daughter_id,emotion_code, game_year, game_month) VALUES (2900,'NEUTRAL', 1, 1);
INSERT INTO tbl_member_material(material_id,member_id,source_id,material_name)
VALUES (3900,1900,2001,'db-basics.txt');
INSERT INTO tbl_subject_progress(progress_id,material_id,current_subtopic_id) VALUES (4900,3900,2101);
INSERT INTO tbl_chapter_unlock(progress_id,subtopic_id,flashcard_reward_granted) VALUES (4900,2101,FALSE);
INSERT INTO tbl_month_plan(daughter_id,game_year,game_month,plan_state)
VALUES (2900,1,1,'PLANNING');
INSERT INTO tbl_debug_adjustment(daughter_id,field_code,before_value,after_value,request_id,request_fingerprint,response_body)
VALUES (2900,'YEAR_MONTH','{"year":1,"month":2}','{"year":1,"month":1}',
        '00000000-0000-4000-8000-000000019000','fixture:1900:YEAR_MONTH:1:1',
        '{"gameId":"2900","year":1,"month":1}');
-- 기본 헤어·의상은 모든 회원의 옷장에서 즉시 선택할 수 있는 무료 기본 보유품입니다.
INSERT INTO tbl_inventory(member_id,item_id,quantity)
SELECT m.member_id,i.item_id,1 FROM tbl_member m CROSS JOIN tbl_item i
WHERE i.item_code IN ('BASE_HAIR','BASE_OUTFIT')
ON CONFLICT(member_id,item_id) DO NOTHING;
SELECT setval(pg_get_serial_sequence('tbl_member','member_id'),MAX(member_id),true) FROM tbl_member;
SELECT setval(pg_get_serial_sequence('tbl_daughter','daughter_id'),MAX(daughter_id),true) FROM tbl_daughter;
SELECT setval(pg_get_serial_sequence('tbl_member_material','material_id'),MAX(material_id),true) FROM tbl_member_material;
SELECT setval(pg_get_serial_sequence('tbl_subject_progress','progress_id'),MAX(progress_id),true) FROM tbl_subject_progress;

SET CONSTRAINTS ALL IMMEDIATE;
COMMIT;
SELECT current_database() AS database_name, (SELECT count(*) FROM tbl_member) AS restored_members,
       (SELECT count(*) FROM tbl_ending_catalog) AS ending_catalog;
SELECT m.member_id,m.email,m.nickname,a.login_provider,d.daughter_id,d.lifecycle_state,d.current_game_year,d.current_game_month
FROM tbl_member m JOIN tbl_member_auth a USING(member_id) LEFT JOIN tbl_daughter d USING(member_id)
ORDER BY m.member_id;
