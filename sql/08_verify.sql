-- 08_verify.sql | 초기화 또는 데이터 삽입 후 실행. 데이터 수정 없음.
SELECT current_database() AS database_name, version() AS postgres_version;
SELECT extname, extversion FROM pg_extension WHERE extname IN ('vector','btree_gist','pgcrypto') ORDER BY extname;
SELECT count(*) AS total_game_tables FROM information_schema.tables
WHERE table_schema='public' AND table_type='BASE TABLE' AND left(table_name,4)='tbl_';
SELECT count(*) AS total_game_columns FROM information_schema.columns
WHERE table_schema='public' AND left(table_name,4)='tbl_';

-- 테이블별 행 수: 0행이어도 생성 API를 실행할 준비가 된 테이블일 수 있습니다.
SELECT 'tbl_member' AS table_name, count(*) AS row_count FROM public.tbl_member
UNION ALL
SELECT 'tbl_member_auth' AS table_name, count(*) AS row_count FROM public.tbl_member_auth
UNION ALL
SELECT 'tbl_session' AS table_name, count(*) AS row_count FROM public.tbl_session
UNION ALL
SELECT 'tbl_password_reset' AS table_name, count(*) AS row_count FROM public.tbl_password_reset
UNION ALL
SELECT 'tbl_withdrawal' AS table_name, count(*) AS row_count FROM public.tbl_withdrawal
UNION ALL
SELECT 'tbl_subscription_period' AS table_name, count(*) AS row_count FROM public.tbl_subscription_period
UNION ALL
SELECT 'tbl_daughter' AS table_name, count(*) AS row_count FROM public.tbl_daughter
UNION ALL
SELECT 'tbl_daughter_reset' AS table_name, count(*) AS row_count FROM public.tbl_daughter_reset
UNION ALL
SELECT 'tbl_emotion_assessment' AS table_name, count(*) AS row_count FROM public.tbl_emotion_assessment
UNION ALL
SELECT 'tbl_runaway' AS table_name, count(*) AS row_count FROM public.tbl_runaway
UNION ALL
SELECT 'tbl_ending_catalog' AS table_name, count(*) AS row_count FROM public.tbl_ending_catalog
UNION ALL
SELECT 'tbl_daughter_ending' AS table_name, count(*) AS row_count FROM public.tbl_daughter_ending
UNION ALL
SELECT 'tbl_source' AS table_name, count(*) AS row_count FROM public.tbl_source
UNION ALL
SELECT 'tbl_source_cleanup' AS table_name, count(*) AS row_count FROM public.tbl_source_cleanup
UNION ALL
SELECT 'tbl_source_preset' AS table_name, count(*) AS row_count FROM public.tbl_source_preset
UNION ALL
SELECT 'tbl_member_material' AS table_name, count(*) AS row_count FROM public.tbl_member_material
UNION ALL
SELECT 'tbl_member_material_preset' AS table_name, count(*) AS row_count FROM public.tbl_member_material_preset
UNION ALL
SELECT 'tbl_source_processing_attempt' AS table_name, count(*) AS row_count FROM public.tbl_source_processing_attempt
UNION ALL
SELECT 'tbl_source_locator' AS table_name, count(*) AS row_count FROM public.tbl_source_locator
UNION ALL
SELECT 'tbl_source_chunk' AS table_name, count(*) AS row_count FROM public.tbl_source_chunk
UNION ALL
SELECT 'tbl_subtopic' AS table_name, count(*) AS row_count FROM public.tbl_subtopic
UNION ALL
SELECT 'tbl_subtopic_concept' AS table_name, count(*) AS row_count FROM public.tbl_subtopic_concept
UNION ALL
SELECT 'tbl_note_block' AS table_name, count(*) AS row_count FROM public.tbl_note_block
UNION ALL
SELECT 'tbl_note_block_evidence' AS table_name, count(*) AS row_count FROM public.tbl_note_block_evidence
UNION ALL
SELECT 'tbl_archived_note' AS table_name, count(*) AS row_count FROM public.tbl_archived_note
UNION ALL
SELECT 'tbl_archived_note_chapter' AS table_name, count(*) AS row_count FROM public.tbl_archived_note_chapter
UNION ALL
SELECT 'tbl_subject_progress' AS table_name, count(*) AS row_count FROM public.tbl_subject_progress
UNION ALL
SELECT 'tbl_chapter_unlock' AS table_name, count(*) AS row_count FROM public.tbl_chapter_unlock
UNION ALL
SELECT 'tbl_month_plan' AS table_name, count(*) AS row_count FROM public.tbl_month_plan
UNION ALL
SELECT 'tbl_action_slot' AS table_name, count(*) AS row_count FROM public.tbl_action_slot
UNION ALL
SELECT 'tbl_action_result' AS table_name, count(*) AS row_count FROM public.tbl_action_result
UNION ALL
SELECT 'tbl_question' AS table_name, count(*) AS row_count FROM public.tbl_question
UNION ALL
SELECT 'tbl_question_option' AS table_name, count(*) AS row_count FROM public.tbl_question_option
UNION ALL
SELECT 'tbl_question_evidence' AS table_name, count(*) AS row_count FROM public.tbl_question_evidence
UNION ALL
SELECT 'tbl_slot_question' AS table_name, count(*) AS row_count FROM public.tbl_slot_question
UNION ALL
SELECT 'tbl_slot_option' AS table_name, count(*) AS row_count FROM public.tbl_slot_option
UNION ALL
SELECT 'tbl_hint_usage' AS table_name, count(*) AS row_count FROM public.tbl_hint_usage
UNION ALL
SELECT 'tbl_flashcard' AS table_name, count(*) AS row_count FROM public.tbl_flashcard
UNION ALL
SELECT 'tbl_slot_flashcard' AS table_name, count(*) AS row_count FROM public.tbl_slot_flashcard
UNION ALL
SELECT 'tbl_saved_flashcard' AS table_name, count(*) AS row_count FROM public.tbl_saved_flashcard
UNION ALL
SELECT 'tbl_chat' AS table_name, count(*) AS row_count FROM public.tbl_chat
UNION ALL
SELECT 'tbl_rest_chat' AS table_name, count(*) AS row_count FROM public.tbl_rest_chat
UNION ALL
SELECT 'tbl_chat_evidence' AS table_name, count(*) AS row_count FROM public.tbl_chat_evidence
UNION ALL
SELECT 'tbl_festival' AS table_name, count(*) AS row_count FROM public.tbl_festival
UNION ALL
SELECT 'tbl_festival_opponent' AS table_name, count(*) AS row_count FROM public.tbl_festival_opponent
UNION ALL
SELECT 'tbl_festival_entrant' AS table_name, count(*) AS row_count FROM public.tbl_festival_entrant
UNION ALL
SELECT 'tbl_festival_match' AS table_name, count(*) AS row_count FROM public.tbl_festival_match
UNION ALL
SELECT 'tbl_festival_match_side' AS table_name, count(*) AS row_count FROM public.tbl_festival_match_side
UNION ALL
SELECT 'tbl_festival_question' AS table_name, count(*) AS row_count FROM public.tbl_festival_question
UNION ALL
SELECT 'tbl_festival_question_evidence' AS table_name, count(*) AS row_count FROM public.tbl_festival_question_evidence
UNION ALL
SELECT 'tbl_festival_part' AS table_name, count(*) AS row_count FROM public.tbl_festival_part
UNION ALL
SELECT 'tbl_festival_part_evidence' AS table_name, count(*) AS row_count FROM public.tbl_festival_part_evidence
UNION ALL
SELECT 'tbl_festival_solution' AS table_name, count(*) AS row_count FROM public.tbl_festival_solution
UNION ALL
SELECT 'tbl_festival_play' AS table_name, count(*) AS row_count FROM public.tbl_festival_play
UNION ALL
SELECT 'tbl_festival_play_choice' AS table_name, count(*) AS row_count FROM public.tbl_festival_play_choice
UNION ALL
SELECT 'tbl_festival_rank_rule' AS table_name, count(*) AS row_count FROM public.tbl_festival_rank_rule
UNION ALL
SELECT 'tbl_festival_result' AS table_name, count(*) AS row_count FROM public.tbl_festival_result
UNION ALL
SELECT 'tbl_item' AS table_name, count(*) AS row_count FROM public.tbl_item
UNION ALL
SELECT 'tbl_snack_effect' AS table_name, count(*) AS row_count FROM public.tbl_snack_effect
UNION ALL
SELECT 'tbl_shop_offer' AS table_name, count(*) AS row_count FROM public.tbl_shop_offer
UNION ALL
SELECT 'tbl_inventory' AS table_name, count(*) AS row_count FROM public.tbl_inventory
UNION ALL
SELECT 'tbl_purchase' AS table_name, count(*) AS row_count FROM public.tbl_purchase
UNION ALL
SELECT 'tbl_bundle_pool_item' AS table_name, count(*) AS row_count FROM public.tbl_bundle_pool_item
UNION ALL
SELECT 'tbl_bundle_draw' AS table_name, count(*) AS row_count FROM public.tbl_bundle_draw
UNION ALL
SELECT 'tbl_item_use' AS table_name, count(*) AS row_count FROM public.tbl_item_use
UNION ALL
SELECT 'tbl_room_placement' AS table_name, count(*) AS row_count FROM public.tbl_room_placement
UNION ALL
SELECT 'tbl_appearance_image' AS table_name, count(*) AS row_count FROM public.tbl_appearance_image
UNION ALL
SELECT 'tbl_daughter_worn_item' AS table_name, count(*) AS row_count FROM public.tbl_daughter_worn_item
UNION ALL
SELECT 'tbl_ranking_group' AS table_name, count(*) AS row_count FROM public.tbl_ranking_group
UNION ALL
SELECT 'tbl_ranking_entry' AS table_name, count(*) AS row_count FROM public.tbl_ranking_entry
UNION ALL
SELECT 'tbl_debug_adjustment' AS table_name, count(*) AS row_count FROM public.tbl_debug_adjustment
;

SELECT con.contype AS constraint_type, count(*) AS constraint_count
FROM pg_constraint con JOIN pg_namespace ns ON ns.oid=con.connamespace
WHERE ns.nspname='public' GROUP BY con.contype ORDER BY con.contype;
SELECT table_schema, table_name, column_name, udt_name
FROM information_schema.columns WHERE table_schema='public' AND table_name='tbl_source_chunk' AND column_name='embedding';

DO $$
BEGIN
    IF (SELECT count(*) FROM information_schema.tables WHERE table_schema='public' AND table_type='BASE TABLE' AND left(table_name,4)='tbl_') <> 71 THEN
        RAISE EXCEPTION '최신 ERD 기준 71개 게임 테이블이 필요합니다';
    END IF;
    IF (SELECT count(*) FROM information_schema.columns WHERE table_schema='public' AND left(table_name,4)='tbl_') <> 400 THEN
        RAISE EXCEPTION '최신 ERD 기준 400개 컬럼이 필요합니다';
    END IF;
    IF EXISTS (
        SELECT 1 FROM tbl_emotion_assessment
        WHERE game_year IS NULL OR game_year NOT BETWEEN 1 AND 6
           OR game_month IS NULL OR game_month NOT BETWEEN 1 AND 12
    ) THEN
        RAISE EXCEPTION '감정 판정 당시 게임 연차·월 누락 또는 범위 오류';
    END IF;
    IF (SELECT count(*) FROM tbl_ending_catalog)<>10 OR (SELECT count(*) FROM tbl_festival_opponent)<>7 OR (SELECT count(*) FROM tbl_festival_rank_rule)<>4 THEN
        RAISE EXCEPTION '기본 엔딩·상대·등급 데이터 누락';
    END IF;
    IF EXISTS (SELECT 1 FROM tbl_question q WHERE NOT EXISTS (SELECT 1 FROM tbl_question_evidence e WHERE e.question_id=q.question_id)) THEN
        RAISE EXCEPTION '문제은행 원문 근거 누락';
    END IF;
    IF EXISTS (
        SELECT 1 FROM tbl_question q LEFT JOIN tbl_question_option o USING(question_id)
        GROUP BY q.question_id,q.question_kind
        HAVING (q.question_kind='MULTIPLE_CHOICE' AND (count(o.option_id)<>4 OR count(o.option_id) FILTER (WHERE o.is_correct)<>1))
            OR (q.question_kind<>'MULTIPLE_CHOICE' AND count(o.option_id)>0)
    ) THEN RAISE EXCEPTION '문제은행 보기 구성 오류'; END IF;
    IF EXISTS (
        SELECT 1 FROM tbl_slot_question q JOIN tbl_action_slot s USING(slot_id) LEFT JOIN tbl_slot_option o USING(slot_question_id)
        GROUP BY q.slot_question_id,s.activity_type
        HAVING (s.activity_type='MULTIPLE_CHOICE' AND (count(o.slot_option_id)<>4 OR count(o.slot_option_id) FILTER (WHERE o.correct_at_issue)<>1))
            OR (s.activity_type<>'MULTIPLE_CHOICE' AND count(o.slot_option_id)>0)
    ) THEN RAISE EXCEPTION '실제 출제 보기 오류'; END IF;
    IF EXISTS (SELECT 1 FROM tbl_month_plan p JOIN tbl_action_slot s USING(month_plan_id) WHERE p.game_month=10) THEN
        RAISE EXCEPTION '10월에 일반 행동칸 생성';
    END IF;
    IF EXISTS (SELECT 1 FROM tbl_saved_flashcard GROUP BY member_id HAVING count(*)>50) THEN
        RAISE EXCEPTION '보관함 50장 제한 초과';
    END IF;
    IF EXISTS (SELECT 1 FROM tbl_ranking_entry GROUP BY ranking_group_id HAVING count(*)>30) THEN
        RAISE EXCEPTION '랭킹 그룹 30명 한도 초과';
    END IF;
    IF EXISTS (SELECT 1 FROM tbl_festival f JOIN tbl_festival_result r USING(festival_id) WHERE f.festival_state IN ('SKIPPED','RUNAWAY_ABSENT')) THEN
        RAISE EXCEPTION '수확제 불참 시 보상 결과가 없어야 합니다';
    END IF;
    IF EXISTS (SELECT 1 FROM tbl_festival f WHERE f.festival_state IN ('IN_PROGRESS','COMPLETED')
        AND (SELECT count(*) FROM tbl_festival_entrant e WHERE e.festival_id=f.festival_id)<>8) THEN
        RAISE EXCEPTION '수확제 참가자 8명 누락';
    END IF;
    IF EXISTS (SELECT 1 FROM tbl_action_slot s LEFT JOIN tbl_action_result r USING(slot_id)
        WHERE (s.status_code='COMPLETED' AND r.slot_id IS NULL) OR (s.status_code<>'COMPLETED' AND r.slot_id IS NOT NULL)) THEN
        RAISE EXCEPTION '행동칸 완료 상태와 성장 결과 불일치';
    END IF;
    IF EXISTS (SELECT 1 FROM tbl_daughter_ending e JOIN tbl_daughter d USING(daughter_id) WHERE d.lifecycle_state<>'ENDED') THEN
        RAISE EXCEPTION '엔딩 저장 후 회차 상태 불일치';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM tbl_member WHERE member_id=1001 AND gold_balance=1000) THEN
        RAISE NOTICE '신규 회원 1001은 이미 테스트로 변경되었거나 MVP가 입력되지 않았습니다';
    END IF;
    IF EXISTS (SELECT 1 FROM tbl_member WHERE member_id=1209) AND
       (SELECT count(*) FROM tbl_action_slot s JOIN tbl_month_plan p USING(month_plan_id)
        WHERE p.daughter_id=2209 AND s.status_code='COMPLETED' AND s.activity_type IN ('TIMED_OX','MULTIPLE_CHOICE','WRITTEN_ANSWER'))<90 THEN
        RAISE EXCEPTION '농부 엔딩 검증용 90회 아르바이트 누락';
    END IF;
    RAISE NOTICE '기본 구조 및 테스트 데이터 정합성 검증 완료';
END $$;

-- 실제 RAG 준비 여부. NULL 임베딩은 UI·DB fixture이며 검색 모델 검증은 실제 벡터로 별도 수행합니다.
SELECT count(*) AS chunks, count(embedding) AS embedded_chunks FROM tbl_source_chunk;
-- 엔딩 판정 직전의 상태.
SELECT m.email,d.current_game_year,d.current_game_month,d.lifecycle_state,d.affection,d.stress,d.knowledge,d.logic,d.agility,d.sensitivity
FROM tbl_daughter d JOIN tbl_member m USING(member_id) WHERE m.member_id BETWEEN 1201 AND 1212 ORDER BY m.member_id;
-- 랭킹 공동 순위. 미집계 회원의 순위는 NULL, 실제 0점 포함.
SELECT g.ranking_month,g.group_no,m.nickname,e.published_score,
       CASE WHEN e.published_score IS NULL THEN NULL
         ELSE RANK() OVER (PARTITION BY e.ranking_group_id ORDER BY e.published_score DESC NULLS LAST) END AS rank
FROM tbl_ranking_entry e JOIN tbl_ranking_group g USING(ranking_group_id) JOIN tbl_member m USING(member_id)
ORDER BY g.ranking_month DESC,g.group_no,rank NULLS LAST;


-- 기본 로그인 계정과 상황 ID 확인. 비밀번호 해시를 출력하지 않습니다.
SELECT m.member_id,m.email,m.nickname,a.login_provider,d.daughter_id,d.lifecycle_state,d.current_game_year,d.current_game_month
FROM tbl_member m LEFT JOIN tbl_member_auth a USING(member_id) LEFT JOIN tbl_daughter d USING(member_id)
ORDER BY m.member_id;
-- 상점 노출 범위와 현재 판매 여부 확인.
SELECT o.offer_id,i.item_name,o.shop_code,o.offered_price,
    CASE WHEN o.visible_from>CURRENT_TIMESTAMP THEN 'UPCOMING'
         WHEN o.visible_until<=CURRENT_TIMESTAMP THEN 'EXPIRED'
         ELSE 'AVAILABLE' END AS offer_state
FROM tbl_shop_offer o JOIN tbl_item i USING(item_id) ORDER BY o.offer_id;
