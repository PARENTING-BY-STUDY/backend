-- 플래시카드 조회·완료 통합 테스트용 데이터 (ACT-API-014, ACT-API-001)
-- Testcontainers의 격리된 테스트 DB에서 각 테스트 실행 전에 사용한다.
TRUNCATE TABLE tbl_member, tbl_source RESTART IDENTITY CASCADE;

INSERT INTO tbl_member(member_id, email, nickname, terms_agreed_at, privacy_agreed_at, free_hint_next_reset_at)
VALUES (1, 'card1@example.test', '카드회원1', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
       (2, 'card2@example.test', '카드회원2', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

INSERT INTO tbl_daughter(daughter_id, member_id, daughter_name, birth_month, birth_day, lifecycle_state,
                         current_game_year, current_game_month, stress)
VALUES (11, 1, '하나', 1, 1, 'RAISING', 1, 1, 50),
       (12, 2, '두리', 2, 1, 'RAISING', 1, 1, 50);

-- 감정은 판정한 시점의 게임 연차·월을 함께 저장한다. 위 딸의 현재 시점(1년 차 1월)과 맞춘다. (V4)
INSERT INTO tbl_emotion_assessment(emotion_assessment_id, daughter_id, emotion_code, game_year, game_month)
VALUES (15, 11, 'NEUTRAL', 1, 1);

INSERT INTO tbl_source(source_id, content_hash, file_format, size_bytes)
VALUES (21, repeat('a', 64), 'TXT', 100);

-- 모든 처리 단계가 끝난 READY 과목
INSERT INTO tbl_source_processing_attempt(source_id, stage_code, attempt_no, status_code, finished_at, applied_at)
SELECT 21, stage, 1, 'COMPLETED', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM unnest(ARRAY['TEXT_EXTRACTION', 'INDEXING', 'CONCEPT_EXTRACTION', 'CURRICULUM', 'CONTENT_GENERATION']) AS stage;

INSERT INTO tbl_member_material(material_id, member_id, source_id, material_name)
VALUES (31, 1, 21, '데이터베이스');

INSERT INTO tbl_subtopic(subtopic_id, source_id, subtopic_title, sort_no, note_prepared_at)
VALUES (51, 21, '키', 1, CURRENT_TIMESTAMP),
       (52, 21, '정규화', 2, CURRENT_TIMESTAMP);

INSERT INTO tbl_source_locator(locator_id, source_id, line_start, line_end)
VALUES (55, 21, 1, 3);

-- 첫 소주제에는 카드 4장, 다음 소주제에는 3장
INSERT INTO tbl_flashcard(card_id, subtopic_id, term, meaning, locator_id)
VALUES (61, 51, '기본키', '행을 구분하는 키', 55),
       (62, 51, '외래키', '다른 테이블을 참조하는 키', 55),
       (63, 51, '고유키', '중복을 막는 키', 55),
       (64, 51, '복합키', '여러 열로 만든 키', 55),
       (65, 52, '제1정규형', '값이 하나씩인 상태', 55),
       (66, 52, '제2정규형', '부분 종속이 없는 상태', 55),
       (67, 52, '제3정규형', '이행 종속이 없는 상태', 55);

INSERT INTO tbl_subject_progress(progress_id, material_id, current_subtopic_id)
VALUES (41, 31, 51);

INSERT INTO tbl_chapter_unlock(progress_id, subtopic_id)
VALUES (41, 51);

INSERT INTO tbl_month_plan(month_plan_id, daughter_id, game_year, game_month, plan_state)
VALUES (71, 11, 1, 1, 'PLANNING');

-- 플래시카드 2칸과 휴식 1칸을 편성하고 아직 시작하지 않은 상태
INSERT INTO tbl_action_slot(slot_id, month_plan_id, slot_no, activity_type, progress_id, status_code)
VALUES (81, 71, 1, 'FLASHCARD', 41, 'NOT_STARTED'),
       (82, 71, 2, 'FLASHCARD', 41, 'NOT_STARTED'),
       (83, 71, 3, 'REST', NULL, 'NOT_STARTED');
