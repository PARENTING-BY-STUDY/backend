-- 04_seed_master.sql | 기획서 기본 목록 및 테스트용 가격·외형 경로
BEGIN;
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
COMMIT;

