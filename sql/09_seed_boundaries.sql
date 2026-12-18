-- 09_seed_boundaries.sql | 선택 실행: reset_all.sql 완료 후 35명 랭킹·50장 플래시카드 경계값
BEGIN;
SET LOCAL search_path TO public;
DO $$ BEGIN
    IF current_database() <> 'parenting_by_study_dev' THEN RAISE EXCEPTION 'parenting_by_study_dev 전용입니다'; END IF;
    IF (SELECT COUNT(*) FROM tbl_member WHERE email IN ('user2@example.test','user3@example.test','user6@example.test','user7@example.test') OR nickname='user8') <> 5
       AND (SELECT COUNT(*) FROM tbl_member WHERE member_id IN (1101,1102,1103,1104,1106)) <> 5 THEN
        RAISE EXCEPTION 'reset_all.sql 또는 reset_all_parallel.sql부터 실행하세요';
    END IF;
    IF EXISTS (SELECT 1 FROM tbl_member WHERE member_id BETWEEN 1301 AND 1330) THEN
        RAISE EXCEPTION '경계값 데이터가 이미 있습니다. reset_all.sql로 초기화 후 실행하세요';
    END IF;
END $$;
INSERT INTO tbl_member(member_id,email,nickname,terms_agreed_at,privacy_agreed_at,free_hint_next_reset_at)
SELECT i,format('boundary%s@example.test',i),format('경계%s',i),CURRENT_TIMESTAMP,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP+interval '24 hours'
FROM generate_series(1301,1330) i;
INSERT INTO tbl_member_auth(member_id,password_hash,login_provider)
SELECT member_id,crypt('Usertest!123',gen_salt('bf',10)),'EMAIL' FROM tbl_member WHERE member_id BETWEEN 1301 AND 1330;
INSERT INTO tbl_ranking_group(ranking_group_id,ranking_month,tier_code,group_no)
VALUES (30001,(date_trunc('month',CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Seoul')-interval '1 month')::date,'BRONZE',1),
       (30002,(date_trunc('month',CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Seoul')-interval '1 month')::date,'BRONZE',2);
INSERT INTO tbl_ranking_entry(ranking_group_id,ranking_month,member_id,published_score)
SELECT 30001,ranking_month,i,CASE WHEN i IN(1301,1302) THEN 950 WHEN i=1303 THEN 800 WHEN i=1330 THEN NULL ELSE 500 END
FROM tbl_ranking_group CROSS JOIN generate_series(1301,1330) i WHERE ranking_group_id=30001;
INSERT INTO tbl_ranking_entry(ranking_group_id,ranking_month,member_id,published_score)
SELECT 30002,g.ranking_month,m.member_id,NULL FROM tbl_ranking_group g CROSS JOIN tbl_member m
WHERE g.ranking_group_id=30002 AND (
    m.email IN ('user2@example.test','user3@example.test','user6@example.test','user7@example.test') OR m.nickname='user8'
    OR (NOT EXISTS (SELECT 1 FROM tbl_member WHERE email='user1@example.test') AND m.member_id IN (1101,1102,1103,1104,1106))
);
INSERT INTO tbl_source(source_id,content_hash,file_format,size_bytes,original_storage_key)
VALUES(2006,'44787b0dd17a7b75b8d9f90066eb6933dc5ac46e952c71522305872fd5c32089','TXT',5356,'fixtures/card-capacity.txt');
INSERT INTO tbl_source_locator(locator_id,source_id,line_start,line_end)
SELECT 40000+i,2006,i,i FROM generate_series(1,51) i;
INSERT INTO tbl_source_processing_attempt(source_id,stage_code,attempt_no,status_code,started_at,finished_at,applied_at)
SELECT 2006,s,1,'COMPLETED',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP FROM unnest(ARRAY['TEXT_EXTRACTION','INDEXING','CONCEPT_EXTRACTION','CURRICULUM','CONTENT_GENERATION']) s;
INSERT INTO tbl_subtopic(subtopic_id,source_id,subtopic_title,sort_no,note_prepared_at)
SELECT 2160+i,2006,format('보관 한도 %s',i),i,CURRENT_TIMESTAMP FROM generate_series(1,17) i;
INSERT INTO tbl_subtopic_concept(subtopic_id,concept_key)
SELECT 2160+i,format('source:2006:CAPACITY_%s',i) FROM generate_series(1,17) i;
INSERT INTO tbl_note_block(block_id,subtopic_id,block_no,block_type,render_payload)
SELECT 42000+i,2160+i,1,'SUMMARY',jsonb_build_object('content',format('보관함 경계값 테스트 카드 %s~%s',3*i-2,3*i)) FROM generate_series(1,17) i;
INSERT INTO tbl_note_block_evidence(block_id,locator_id,evidence_excerpt)
SELECT 42000+i,40000+(3*i-2),format('검증 카드 %s는 보관함 선입선출과 50장 제한을 확인하는 테스트 식별자입니다.',lpad((3*i-2)::text,2,'0')) FROM generate_series(1,17) i;
INSERT INTO tbl_flashcard(card_id,subtopic_id,term,meaning,locator_id)
SELECT 43000+i,2161+(i-1)/3,format('검증 카드 %s',lpad(i::text,2,'0')),
format('검증 카드 %s는 보관함 선입선출과 50장 제한을 확인하는 테스트 식별자입니다.',lpad(i::text,2,'0')),40000+i FROM generate_series(1,51) i;
INSERT INTO tbl_member_material(material_id,member_id,source_id,material_name) VALUES (3301,1301,2006,'card-capacity.txt');
INSERT INTO tbl_subject_progress(progress_id,material_id,current_subtopic_id) VALUES (4301,3301,2177);
INSERT INTO tbl_chapter_unlock(progress_id,subtopic_id,flashcard_reward_granted)
SELECT 4301,2160+i,i<17 FROM generate_series(1,17) i;
INSERT INTO tbl_saved_flashcard(member_id,card_id,subject_label_at_save,saved_at)
SELECT 1301,43000+i,'card-capacity.txt',CURRENT_TIMESTAMP - (51-i)*interval '1 minute' FROM generate_series(1,50) i;
INSERT INTO tbl_daughter(daughter_id,member_id,daughter_name,birth_month,birth_day,lifecycle_state) VALUES (2301,1301,'하나',1,1,'RAISING');
INSERT INTO tbl_emotion_assessment(daughter_id,emotion_code) VALUES (2301,'NEUTRAL');
INSERT INTO tbl_inventory(member_id,item_id,quantity)
SELECT 1301,item_id,1 FROM tbl_item WHERE item_code IN ('BASE_HAIR','BASE_OUTFIT')
ON CONFLICT(member_id,item_id) DO NOTHING;
INSERT INTO tbl_month_plan(month_plan_id,daughter_id,game_year,game_month,plan_state) VALUES (43001,2301,1,1,'PLANNING');
INSERT INTO tbl_action_slot(month_plan_id,slot_no,activity_type,progress_id,status_code)
VALUES (43001,1,'FLASHCARD',4301,'NOT_STARTED'),(43001,2,'REST',NULL,'NOT_STARTED'),(43001,3,'REST',NULL,'NOT_STARTED');
-- 기존 50장 상태에서 마지막 카드 43051을 보관하면 43001이 제거되고 50장이 유지되는지 API로 검증.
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

