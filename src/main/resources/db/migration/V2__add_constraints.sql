-- V2__add_constraints.sql | Flyway-managed transaction
SET LOCAL search_path TO public;

-- 기존 TEXT의 자유 형식과 구조화 JSON 값을 함께 사용할 수 있습니다.
CREATE OR REPLACE FUNCTION public.erd_metadata(value TEXT)
RETURNS JSONB LANGUAGE plpgsql IMMUTABLE STRICT AS $fn$
BEGIN
    IF left(ltrim(value),1) <> '{' THEN RETURN NULL; END IF;
    RETURN value::jsonb;
EXCEPTION WHEN invalid_text_representation THEN RETURN NULL;
END;
$fn$;


-- 복합 FK의 참조 대상 고유키를 먼저 정의합니다.
ALTER TABLE tbl_member_auth ADD CONSTRAINT uq_2_1 UNIQUE (login_provider, provider_subject);
ALTER TABLE tbl_daughter_reset ADD CONSTRAINT uq_8_1 UNIQUE (member_id, request_id);
ALTER TABLE tbl_source_cleanup ADD CONSTRAINT uq_14_1 UNIQUE (source_id, target_type, target_key);
ALTER TABLE tbl_member_material ADD CONSTRAINT uq_16_1 UNIQUE (member_id, source_id);
ALTER TABLE tbl_source_processing_attempt ADD CONSTRAINT uq_18_1 UNIQUE (source_id, stage_code, attempt_no);
ALTER TABLE tbl_subtopic ADD CONSTRAINT uq_21_1 UNIQUE (source_id, sort_no);
ALTER TABLE tbl_note_block ADD CONSTRAINT uq_23_1 UNIQUE (subtopic_id, block_no);
ALTER TABLE tbl_month_plan ADD CONSTRAINT uq_29_1 UNIQUE (daughter_id, game_year, game_month);
ALTER TABLE tbl_action_slot ADD CONSTRAINT uq_30_1 UNIQUE (month_plan_id, slot_no);
ALTER TABLE tbl_question_option ADD CONSTRAINT uq_33_1 UNIQUE (question_id, option_no);
ALTER TABLE tbl_slot_question ADD CONSTRAINT uq_35_1 UNIQUE (slot_id, question_no);
ALTER TABLE tbl_slot_option ADD CONSTRAINT uq_36_1 UNIQUE (slot_question_id, display_no);
ALTER TABLE tbl_slot_option ADD CONSTRAINT uq_36_2 UNIQUE (slot_question_id, slot_option_id);
ALTER TABLE tbl_slot_flashcard ADD CONSTRAINT uq_39_1 UNIQUE (slot_id, display_no);
ALTER TABLE tbl_slot_flashcard ADD CONSTRAINT uq_39_2 UNIQUE (slot_id, card_id);
ALTER TABLE tbl_saved_flashcard ADD CONSTRAINT uq_40_1 UNIQUE (member_id, card_id);
ALTER TABLE tbl_festival ADD CONSTRAINT uq_44_1 UNIQUE (daughter_id, game_year);
ALTER TABLE tbl_festival_entrant ADD CONSTRAINT uq_46_1 UNIQUE (festival_id, seed_no);
ALTER TABLE tbl_festival_entrant ADD CONSTRAINT uq_46_2 UNIQUE (festival_id, opponent_id);
ALTER TABLE tbl_festival_match ADD CONSTRAINT uq_47_1 UNIQUE (festival_id, bracket_round, position_no);
ALTER TABLE tbl_festival_match_side ADD CONSTRAINT uq_48_1 UNIQUE (match_id, side_no);
ALTER TABLE tbl_festival_question ADD CONSTRAINT uq_49_1 UNIQUE (match_id, question_no);
ALTER TABLE tbl_festival_solution ADD CONSTRAINT uq_53_1 UNIQUE (festival_question_id, part_id);
ALTER TABLE tbl_festival_play_choice ADD CONSTRAINT uq_55_1 UNIQUE (play_id, part_id);
ALTER TABLE tbl_inventory ADD CONSTRAINT uq_61_1 UNIQUE (member_id, item_id);
ALTER TABLE tbl_bundle_draw ADD CONSTRAINT uq_64_1 UNIQUE (purchase_id, draw_no);
ALTER TABLE tbl_room_placement ADD CONSTRAINT uq_66_1 UNIQUE (member_id, spot_code);
ALTER TABLE tbl_ranking_group ADD CONSTRAINT uq_69_1 UNIQUE (ranking_month, tier_code, group_no);
ALTER TABLE tbl_ranking_group ADD CONSTRAINT uq_69_2 UNIQUE (ranking_group_id, ranking_month);
ALTER TABLE tbl_ranking_entry ADD CONSTRAINT uq_70_1 UNIQUE (ranking_month, member_id);
ALTER TABLE tbl_subscription_period ADD CONSTRAINT ex_subscription_period_overlap EXCLUDE USING gist (member_id WITH =, tstzrange(starts_at, ends_at, '[)') WITH &&);

ALTER TABLE tbl_member ADD CONSTRAINT ck_1_1 CHECK (char_length(btrim(nickname)) BETWEEN 2 AND 16 AND nickname = btrim(nickname));
ALTER TABLE tbl_member ADD CONSTRAINT ck_1_2 CHECK (free_hints_used_in_cycle BETWEEN 0 AND 2);
ALTER TABLE tbl_member ADD CONSTRAINT ck_1_3 CHECK (gold_balance >= 0);
ALTER TABLE tbl_member ADD CONSTRAINT ck_1_4 CHECK (jsonb_typeof(idempotency_records) = 'object');

ALTER TABLE tbl_member_auth ADD CONSTRAINT ck_2_1 CHECK (login_provider IN ('EMAIL','KAKAO','NAVER','GOOGLE'));
ALTER TABLE tbl_member_auth ADD CONSTRAINT ck_2_2 CHECK ((login_provider = 'EMAIL' AND password_hash IS NOT NULL AND provider_subject IS NULL) OR (login_provider <> 'EMAIL' AND password_hash IS NULL AND provider_subject IS NOT NULL));
ALTER TABLE tbl_member_auth ADD CONSTRAINT ck_2_3 CHECK (failure_count >= 0);
ALTER TABLE tbl_member_auth ADD CONSTRAINT fk_2_member_id FOREIGN KEY (member_id) REFERENCES tbl_member (member_id) ON DELETE CASCADE ON UPDATE RESTRICT;

ALTER TABLE tbl_session ADD CONSTRAINT ck_3_1 CHECK (revoked_reason IN ('REPLACED','LOGOUT','PASSWORD_RESET','WITHDRAWAL','EXPIRED'));
ALTER TABLE tbl_session ADD CONSTRAINT ck_3_2 CHECK ((revoked_at IS NULL) = (revoked_reason IS NULL));
ALTER TABLE tbl_session ADD CONSTRAINT ck_3_3 CHECK (last_activity_at >= issued_at);
ALTER TABLE tbl_session ADD CONSTRAINT fk_3_member_id FOREIGN KEY (member_id) REFERENCES tbl_member (member_id) ON DELETE CASCADE ON UPDATE RESTRICT;

ALTER TABLE tbl_password_reset ADD CONSTRAINT ck_4_1 CHECK (used_at IS NULL OR used_at >= issued_at);
ALTER TABLE tbl_password_reset ADD CONSTRAINT ck_4_2 CHECK (revoked_at IS NULL OR revoked_at >= issued_at);
ALTER TABLE tbl_password_reset ADD CONSTRAINT fk_4_member_id FOREIGN KEY (member_id) REFERENCES tbl_member (member_id) ON DELETE CASCADE ON UPDATE RESTRICT;

ALTER TABLE tbl_withdrawal ADD CONSTRAINT ck_5_1 CHECK (purge_not_before >= requested_at);
ALTER TABLE tbl_withdrawal ADD CONSTRAINT ck_5_2 CHECK (cancelled_at IS NULL OR cancelled_at >= requested_at);
ALTER TABLE tbl_withdrawal ADD CONSTRAINT fk_5_member_id FOREIGN KEY (member_id) REFERENCES tbl_member (member_id) ON DELETE CASCADE ON UPDATE RESTRICT;

ALTER TABLE tbl_subscription_period ADD CONSTRAINT ck_6_1 CHECK (ends_at > starts_at);
ALTER TABLE tbl_subscription_period ADD CONSTRAINT fk_6_member_id FOREIGN KEY (member_id) REFERENCES tbl_member (member_id) ON DELETE CASCADE ON UPDATE RESTRICT;

ALTER TABLE tbl_daughter ADD CONSTRAINT ck_7_1 CHECK (daughter_name !~ '[[:space:]]' AND char_length(daughter_name) BETWEEN 1 AND 8);
ALTER TABLE tbl_daughter ADD CONSTRAINT ck_7_2 CHECK (birth_month BETWEEN 1 AND 12);
ALTER TABLE tbl_daughter ADD CONSTRAINT ck_7_3 CHECK (birth_day BETWEEN 1 AND CASE birth_month WHEN 2 THEN 29 WHEN 4 THEN 30 WHEN 6 THEN 30 WHEN 9 THEN 30 WHEN 11 THEN 30 ELSE 31 END);
ALTER TABLE tbl_daughter ADD CONSTRAINT ck_7_4 CHECK (lifecycle_state IN ('RAISING','RUNAWAY','ENDED'));
ALTER TABLE tbl_daughter ADD CONSTRAINT ck_7_5 CHECK (current_game_year BETWEEN 1 AND 6);
ALTER TABLE tbl_daughter ADD CONSTRAINT ck_7_6 CHECK (current_game_month BETWEEN 1 AND 12);
ALTER TABLE tbl_daughter ADD CONSTRAINT ck_7_7 CHECK (affection BETWEEN 0 AND 100);
ALTER TABLE tbl_daughter ADD CONSTRAINT ck_7_8 CHECK (stress BETWEEN 0 AND 200);
ALTER TABLE tbl_daughter ADD CONSTRAINT ck_7_9 CHECK (knowledge BETWEEN 0 AND 200);
ALTER TABLE tbl_daughter ADD CONSTRAINT ck_7_10 CHECK (logic BETWEEN 0 AND 200);
ALTER TABLE tbl_daughter ADD CONSTRAINT ck_7_11 CHECK (agility BETWEEN 0 AND 200);
ALTER TABLE tbl_daughter ADD CONSTRAINT ck_7_12 CHECK (sensitivity BETWEEN 0 AND 200);
ALTER TABLE tbl_daughter ADD CONSTRAINT fk_7_member_id FOREIGN KEY (member_id) REFERENCES tbl_member (member_id) ON DELETE CASCADE ON UPDATE RESTRICT;

ALTER TABLE tbl_daughter_reset ADD CONSTRAINT fk_8_member_id FOREIGN KEY (member_id) REFERENCES tbl_member (member_id) ON DELETE CASCADE ON UPDATE RESTRICT;

ALTER TABLE tbl_emotion_assessment ADD CONSTRAINT ck_9_1 CHECK (emotion_code IN ('HAPPY','NEUTRAL','DEPRESSED','ANGRY'));
ALTER TABLE tbl_emotion_assessment ADD CONSTRAINT fk_9_daughter_id FOREIGN KEY (daughter_id) REFERENCES tbl_daughter (daughter_id) ON DELETE CASCADE ON UPDATE RESTRICT;

ALTER TABLE tbl_runaway ADD CONSTRAINT ck_10_1 CHECK (start_game_year BETWEEN 1 AND 6);
ALTER TABLE tbl_runaway ADD CONSTRAINT ck_10_2 CHECK (start_game_month BETWEEN 1 AND 12);
ALTER TABLE tbl_runaway ADD CONSTRAINT ck_10_3 CHECK (duration_months IN (2,3));
ALTER TABLE tbl_runaway ADD CONSTRAINT ck_10_4 CHECK (returned_at IS NULL OR returned_at >= triggered_at);
ALTER TABLE tbl_runaway ADD CONSTRAINT fk_10_daughter_id FOREIGN KEY (daughter_id) REFERENCES tbl_daughter (daughter_id) ON DELETE CASCADE ON UPDATE RESTRICT;

ALTER TABLE tbl_ending_catalog ADD CONSTRAINT ck_11_1 CHECK (ending_code IN ('DEMON_KING','QUEEN','ROYAL_MAGE','CHANCELLOR','JUDGE','KNIGHT','WRITER','TUTOR','FARMER','UNEMPLOYED'));
ALTER TABLE tbl_ending_catalog ADD CONSTRAINT ck_11_2 CHECK (grade_code IN ('S','A','B','C','D','E','F'));
ALTER TABLE tbl_ending_catalog ADD CONSTRAINT ck_11_3 CHECK (priority BETWEEN 0 AND 9);
ALTER TABLE tbl_ending_catalog ADD CONSTRAINT ck_11_4 CHECK (access_code IN ('FREE','PAID'));

ALTER TABLE tbl_daughter_ending ADD CONSTRAINT ck_12_1 CHECK (subscription_at_judgment IN ('FREE','PAID'));
ALTER TABLE tbl_daughter_ending ADD CONSTRAINT ck_12_2 CHECK (locked_ending_id IS NULL OR locked_ending_id <> granted_ending_id);
ALTER TABLE tbl_daughter_ending ADD CONSTRAINT fk_12_daughter_id FOREIGN KEY (daughter_id) REFERENCES tbl_daughter (daughter_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE tbl_daughter_ending ADD CONSTRAINT fk_12_granted_ending_id FOREIGN KEY (granted_ending_id) REFERENCES tbl_ending_catalog (ending_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE tbl_daughter_ending ADD CONSTRAINT fk_12_locked_ending_id FOREIGN KEY (locked_ending_id) REFERENCES tbl_ending_catalog (ending_id) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE tbl_source ADD CONSTRAINT ck_13_1 CHECK (file_format IN ('PDF','TXT','DOC','DOCX','HWP','HWPX','MD'));
ALTER TABLE tbl_source ADD CONSTRAINT ck_13_2 CHECK (size_bytes > 0);
ALTER TABLE tbl_source ADD CONSTRAINT ck_13_3 CHECK (content_hash ~ '^[0-9a-f]{64}$');
ALTER TABLE tbl_source ADD CONSTRAINT ck_13_4 CHECK ((file_format = 'PDF' AND pdf_page_count IS NOT NULL AND pdf_page_count > 0) OR (file_format <> 'PDF' AND pdf_page_count IS NULL));

ALTER TABLE tbl_source_cleanup ADD CONSTRAINT ck_14_1 CHECK (target_type IN ('FILE','GRAPH'));
ALTER TABLE tbl_source_cleanup ADD CONSTRAINT ck_14_2 CHECK (status_code IN ('PENDING','PROCESSING','FAILED','COMPLETED','CANCELLED'));
ALTER TABLE tbl_source_cleanup ADD CONSTRAINT ck_14_3 CHECK (retry_count >= 0);
ALTER TABLE tbl_source_cleanup ADD CONSTRAINT fk_14_source_id FOREIGN KEY (source_id) REFERENCES tbl_source (source_id) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE tbl_source_preset ADD CONSTRAINT fk_15_source_id FOREIGN KEY (source_id) REFERENCES tbl_source (source_id) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE tbl_member_material ADD CONSTRAINT fk_16_member_id FOREIGN KEY (member_id) REFERENCES tbl_member (member_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE tbl_member_material ADD CONSTRAINT fk_16_source_id FOREIGN KEY (source_id) REFERENCES tbl_source (source_id) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE tbl_member_material_preset ADD CONSTRAINT fk_17_material_id FOREIGN KEY (material_id) REFERENCES tbl_member_material (material_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE tbl_member_material_preset ADD CONSTRAINT fk_17_preset_id FOREIGN KEY (preset_id) REFERENCES tbl_source_preset (preset_id) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE tbl_source_processing_attempt ADD CONSTRAINT ck_18_1 CHECK (stage_code IN ('TEXT_EXTRACTION','INDEXING','CONCEPT_EXTRACTION','CURRICULUM','CONTENT_GENERATION'));
ALTER TABLE tbl_source_processing_attempt ADD CONSTRAINT ck_18_2 CHECK (status_code IN ('PENDING','PROCESSING','COMPLETED','FAILED'));
ALTER TABLE tbl_source_processing_attempt ADD CONSTRAINT ck_18_3 CHECK (attempt_no >= 1);
ALTER TABLE tbl_source_processing_attempt ADD CONSTRAINT ck_18_4 CHECK (token_count >= 0);
ALTER TABLE tbl_source_processing_attempt ADD CONSTRAINT ck_18_5 CHECK (finished_at IS NULL OR finished_at >= started_at);
ALTER TABLE tbl_source_processing_attempt ADD CONSTRAINT ck_18_6 CHECK (applied_at IS NULL OR (status_code IN ('COMPLETED','FAILED') AND finished_at IS NOT NULL AND applied_at >= finished_at));
ALTER TABLE tbl_source_processing_attempt ADD CONSTRAINT fk_18_source_id FOREIGN KEY (source_id) REFERENCES tbl_source (source_id) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE tbl_source_locator ADD CONSTRAINT ck_19_1 CHECK (page_no > 0);
ALTER TABLE tbl_source_locator ADD CONSTRAINT ck_19_2 CHECK (line_start > 0);
ALTER TABLE tbl_source_locator ADD CONSTRAINT ck_19_3 CHECK (line_end >= line_start);
ALTER TABLE tbl_source_locator ADD CONSTRAINT ck_19_4 CHECK ((line_start IS NULL) = (line_end IS NULL));
ALTER TABLE tbl_source_locator ADD CONSTRAINT ck_19_5 CHECK (paragraph_no > 0);
ALTER TABLE tbl_source_locator ADD CONSTRAINT ck_19_6 CHECK (num_nonnulls(page_no,line_start,heading,paragraph_no) >= 1);
ALTER TABLE tbl_source_locator ADD CONSTRAINT fk_19_source_id FOREIGN KEY (source_id) REFERENCES tbl_source (source_id) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE tbl_source_chunk ADD CONSTRAINT fk_20_locator_id FOREIGN KEY (locator_id) REFERENCES tbl_source_locator (locator_id) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE tbl_subtopic ADD CONSTRAINT ck_21_1 CHECK (sort_no >= 1);
ALTER TABLE tbl_subtopic ADD CONSTRAINT fk_21_source_id FOREIGN KEY (source_id) REFERENCES tbl_source (source_id) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE tbl_subtopic_concept ADD CONSTRAINT fk_22_subtopic_id FOREIGN KEY (subtopic_id) REFERENCES tbl_subtopic (subtopic_id) ON DELETE CASCADE ON UPDATE RESTRICT;

ALTER TABLE tbl_note_block ADD CONSTRAINT ck_23_1 CHECK (block_no >= 1);
ALTER TABLE tbl_note_block ADD CONSTRAINT ck_23_2 CHECK (block_type IN ('QA','CONCEPT_MAP','COMPARISON_TABLE','TIMELINE','FORMULA_EXAMPLE','EXCERPT_EXPLANATION','CODE_OUTPUT','COMMON_CONFUSION','SUMMARY'));
ALTER TABLE tbl_note_block ADD CONSTRAINT ck_23_3 CHECK (jsonb_typeof(render_payload) = 'object');
ALTER TABLE tbl_note_block ADD CONSTRAINT fk_23_subtopic_id FOREIGN KEY (subtopic_id) REFERENCES tbl_subtopic (subtopic_id) ON DELETE CASCADE ON UPDATE RESTRICT;

ALTER TABLE tbl_note_block_evidence ADD CONSTRAINT fk_24_block_id FOREIGN KEY (block_id) REFERENCES tbl_note_block (block_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE tbl_note_block_evidence ADD CONSTRAINT fk_24_locator_id FOREIGN KEY (locator_id) REFERENCES tbl_source_locator (locator_id) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE tbl_archived_note ADD CONSTRAINT ck_25_1 CHECK (archive_reason IN ('SUBJECT_DELETED','ENDING_COMPLETED'));
ALTER TABLE tbl_archived_note ADD CONSTRAINT fk_25_material_id FOREIGN KEY (material_id) REFERENCES tbl_member_material (material_id) ON DELETE CASCADE ON UPDATE RESTRICT;

ALTER TABLE tbl_archived_note_chapter ADD CONSTRAINT fk_26_archived_note_id FOREIGN KEY (archived_note_id) REFERENCES tbl_archived_note (archived_note_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE tbl_archived_note_chapter ADD CONSTRAINT fk_26_subtopic_id FOREIGN KEY (subtopic_id) REFERENCES tbl_subtopic (subtopic_id) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE tbl_subject_progress ADD CONSTRAINT fk_27_material_id FOREIGN KEY (material_id) REFERENCES tbl_member_material (material_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE tbl_subject_progress ADD CONSTRAINT fk_27_current_subtopic_id FOREIGN KEY (current_subtopic_id) REFERENCES tbl_subtopic (subtopic_id) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE tbl_chapter_unlock ADD CONSTRAINT fk_28_progress_id FOREIGN KEY (progress_id) REFERENCES tbl_subject_progress (progress_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE tbl_chapter_unlock ADD CONSTRAINT fk_28_subtopic_id FOREIGN KEY (subtopic_id) REFERENCES tbl_subtopic (subtopic_id) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE tbl_month_plan ADD CONSTRAINT ck_29_1 CHECK (game_year BETWEEN 1 AND 6);
ALTER TABLE tbl_month_plan ADD CONSTRAINT ck_29_2 CHECK (game_month BETWEEN 1 AND 12);
ALTER TABLE tbl_month_plan ADD CONSTRAINT ck_29_3 CHECK (plan_state IN ('PLANNING','IN_PROGRESS','WAITING_FOR_SUBTOPIC','COMPLETED','SKIPPED'));
ALTER TABLE tbl_month_plan ADD CONSTRAINT fk_29_daughter_id FOREIGN KEY (daughter_id) REFERENCES tbl_daughter (daughter_id) ON DELETE CASCADE ON UPDATE RESTRICT;

ALTER TABLE tbl_action_slot ADD CONSTRAINT ck_30_1 CHECK (slot_no BETWEEN 1 AND 3);
ALTER TABLE tbl_action_slot ADD CONSTRAINT ck_30_2 CHECK (activity_type IN ('FLASHCARD','TIMED_OX','MULTIPLE_CHOICE','WRITTEN_ANSWER','REST'));
ALTER TABLE tbl_action_slot ADD CONSTRAINT ck_30_3 CHECK (status_code IN ('NOT_STARTED','IN_PROGRESS','COMPLETED'));
ALTER TABLE tbl_action_slot ADD CONSTRAINT ck_30_4 CHECK (initial_stress BETWEEN 0 AND 200);
ALTER TABLE tbl_action_slot ADD CONSTRAINT ck_30_5 CHECK ((activity_type = 'REST' AND progress_id IS NULL AND subtopic_id IS NULL) OR (activity_type <> 'REST' AND progress_id IS NOT NULL AND (status_code = 'NOT_STARTED' OR subtopic_id IS NOT NULL)));
ALTER TABLE tbl_action_slot ADD CONSTRAINT fk_30_month_plan_id FOREIGN KEY (month_plan_id) REFERENCES tbl_month_plan (month_plan_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE tbl_action_slot ADD CONSTRAINT fk_30_progress_id FOREIGN KEY (progress_id) REFERENCES tbl_subject_progress (progress_id) ON DELETE NO ACTION ON UPDATE RESTRICT DEFERRABLE INITIALLY DEFERRED;
ALTER TABLE tbl_action_slot ADD CONSTRAINT fk_30_subtopic_id FOREIGN KEY (subtopic_id) REFERENCES tbl_subtopic (subtopic_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE tbl_action_slot ADD CONSTRAINT fk_30_start_emotion_id FOREIGN KEY (start_emotion_id) REFERENCES tbl_emotion_assessment (emotion_assessment_id) ON DELETE SET NULL ON UPDATE RESTRICT;

ALTER TABLE tbl_action_result ADD CONSTRAINT ck_31_1 CHECK (gold_earned >= 0);
ALTER TABLE tbl_action_result ADD CONSTRAINT ck_31_2 CHECK (knowledge_delta BETWEEN -200 AND 200);
ALTER TABLE tbl_action_result ADD CONSTRAINT ck_31_3 CHECK (logic_delta BETWEEN -200 AND 200);
ALTER TABLE tbl_action_result ADD CONSTRAINT ck_31_4 CHECK (agility_delta BETWEEN -200 AND 200);
ALTER TABLE tbl_action_result ADD CONSTRAINT ck_31_5 CHECK (sensitivity_delta BETWEEN -200 AND 200);
ALTER TABLE tbl_action_result ADD CONSTRAINT ck_31_6 CHECK (stress_delta BETWEEN -200 AND 200);
ALTER TABLE tbl_action_result ADD CONSTRAINT ck_31_7 CHECK (affection_delta BETWEEN -100 AND 100);
ALTER TABLE tbl_action_result ADD CONSTRAINT fk_31_slot_id FOREIGN KEY (slot_id) REFERENCES tbl_action_slot (slot_id) ON DELETE CASCADE ON UPDATE RESTRICT;

ALTER TABLE tbl_question ADD CONSTRAINT ck_32_1 CHECK (question_kind IN ('TIMED_OX','MULTIPLE_CHOICE','WRITTEN_ANSWER'));
ALTER TABLE tbl_question ADD CONSTRAINT ck_32_2 CHECK (subjective_kind IN ('DEFINITION','APPLICATION','COMPARISON'));
ALTER TABLE tbl_question ADD CONSTRAINT ck_32_3 CHECK (btrim(prompt) <> '');
ALTER TABLE tbl_question ADD CONSTRAINT ck_32_4 CHECK (cardinality(concept_keys) > 0);
ALTER TABLE tbl_question ADD CONSTRAINT ck_32_5 CHECK ((question_kind = 'TIMED_OX') = (truth_answer IS NOT NULL));
ALTER TABLE tbl_question ADD CONSTRAINT ck_32_6 CHECK ((question_kind = 'WRITTEN_ANSWER' AND subjective_kind IS NOT NULL AND model_answer IS NOT NULL AND grading_criteria IS NOT NULL AND keywords IS NOT NULL) OR (question_kind <> 'WRITTEN_ANSWER' AND subjective_kind IS NULL AND model_answer IS NULL AND grading_criteria IS NULL AND keywords IS NULL));
ALTER TABLE tbl_question ADD CONSTRAINT ck_32_7 CHECK (base_question_id <> question_id);
ALTER TABLE tbl_question ADD CONSTRAINT fk_32_subtopic_id FOREIGN KEY (subtopic_id) REFERENCES tbl_subtopic (subtopic_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE tbl_question ADD CONSTRAINT fk_32_hint_block_id FOREIGN KEY (hint_block_id) REFERENCES tbl_note_block (block_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE tbl_question ADD CONSTRAINT fk_32_base_question_id FOREIGN KEY (base_question_id) REFERENCES tbl_question (question_id) ON DELETE CASCADE ON UPDATE RESTRICT;

ALTER TABLE tbl_question_option ADD CONSTRAINT ck_33_1 CHECK (option_no BETWEEN 1 AND 4);
ALTER TABLE tbl_question_option ADD CONSTRAINT ck_33_2 CHECK (btrim(option_text) <> '');
ALTER TABLE tbl_question_option ADD CONSTRAINT fk_33_question_id FOREIGN KEY (question_id) REFERENCES tbl_question (question_id) ON DELETE CASCADE ON UPDATE RESTRICT;

ALTER TABLE tbl_question_evidence ADD CONSTRAINT fk_34_question_id FOREIGN KEY (question_id) REFERENCES tbl_question (question_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE tbl_question_evidence ADD CONSTRAINT fk_34_locator_id FOREIGN KEY (locator_id) REFERENCES tbl_source_locator (locator_id) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE tbl_slot_question ADD CONSTRAINT ck_35_1 CHECK (question_no BETWEEN 1 AND 3);
ALTER TABLE tbl_slot_question ADD CONSTRAINT ck_35_2 CHECK (answer_state IN ('SUBMITTED','TIMED_OUT','RETRY_PENDING','UNGRADABLE'));
ALTER TABLE tbl_slot_question ADD CONSTRAINT ck_35_3 CHECK (num_nonnulls(selected_slot_option_id,truth_value,written_answer) <= 1);
ALTER TABLE tbl_slot_question ADD CONSTRAINT ck_35_4 CHECK (stress_delta BETWEEN -200 AND 200);
ALTER TABLE tbl_slot_question ADD CONSTRAINT ck_35_5 CHECK ((answer_state IS NULL AND is_correct IS NULL AND answered_at IS NULL AND stress_delta IS NULL) OR (answer_state = 'RETRY_PENDING' AND is_correct IS NULL AND answered_at IS NULL AND stress_delta IS NULL AND written_answer IS NOT NULL AND COALESCE(erd_metadata(grading_basis)->>'submissionRequestId','') <> '' AND COALESCE(jsonb_typeof(erd_metadata(grading_basis)->'gradingSnapshot'),'') = 'object') OR (answer_state = 'UNGRADABLE' AND is_correct IS NULL AND answered_at IS NOT NULL AND stress_delta = 0) OR (answer_state = 'SUBMITTED' AND is_correct IS NOT NULL AND answered_at IS NOT NULL AND stress_delta IS NOT NULL) OR (answer_state = 'TIMED_OUT' AND is_correct = FALSE AND answered_at IS NOT NULL AND stress_delta IS NOT NULL));
ALTER TABLE tbl_slot_question ADD CONSTRAINT fk_35_slot_id FOREIGN KEY (slot_id) REFERENCES tbl_action_slot (slot_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE tbl_slot_question ADD CONSTRAINT fk_35_original_question_id FOREIGN KEY (original_question_id) REFERENCES tbl_question (question_id) ON DELETE SET NULL ON UPDATE RESTRICT;
ALTER TABLE tbl_slot_question ADD CONSTRAINT fk_35_shield_item_use_id FOREIGN KEY (shield_item_use_id) REFERENCES tbl_item_use (item_use_id) ON DELETE NO ACTION ON UPDATE RESTRICT DEFERRABLE INITIALLY DEFERRED;
ALTER TABLE tbl_slot_question ADD CONSTRAINT fk_35_selected_slot_option_id FOREIGN KEY (slot_question_id, selected_slot_option_id) REFERENCES public.tbl_slot_option (slot_question_id, slot_option_id) DEFERRABLE INITIALLY DEFERRED;

ALTER TABLE tbl_slot_option ADD CONSTRAINT ck_36_1 CHECK (display_no BETWEEN 1 AND 4);
ALTER TABLE tbl_slot_option ADD CONSTRAINT fk_36_slot_question_id FOREIGN KEY (slot_question_id) REFERENCES tbl_slot_question (slot_question_id) ON DELETE CASCADE ON UPDATE RESTRICT;

ALTER TABLE tbl_hint_usage ADD CONSTRAINT fk_37_slot_question_id FOREIGN KEY (slot_question_id) REFERENCES tbl_slot_question (slot_question_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE tbl_hint_usage ADD CONSTRAINT fk_37_ticket_item_use_id FOREIGN KEY (ticket_item_use_id) REFERENCES tbl_item_use (item_use_id) ON DELETE NO ACTION ON UPDATE RESTRICT DEFERRABLE INITIALLY DEFERRED;

ALTER TABLE tbl_flashcard ADD CONSTRAINT ck_38_1 CHECK (btrim(term) <> '' AND btrim(meaning) <> '');
ALTER TABLE tbl_flashcard ADD CONSTRAINT fk_38_subtopic_id FOREIGN KEY (subtopic_id) REFERENCES tbl_subtopic (subtopic_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE tbl_flashcard ADD CONSTRAINT fk_38_locator_id FOREIGN KEY (locator_id) REFERENCES tbl_source_locator (locator_id) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE tbl_slot_flashcard ADD CONSTRAINT ck_39_1 CHECK (display_no BETWEEN 1 AND 3);
ALTER TABLE tbl_slot_flashcard ADD CONSTRAINT ck_39_2 CHECK (choice_code IN ('PASS','SAVE'));
ALTER TABLE tbl_slot_flashcard ADD CONSTRAINT ck_39_3 CHECK ((choice_code IS NULL) = (chosen_at IS NULL));
ALTER TABLE tbl_slot_flashcard ADD CONSTRAINT fk_39_slot_id FOREIGN KEY (slot_id) REFERENCES tbl_action_slot (slot_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE tbl_slot_flashcard ADD CONSTRAINT fk_39_card_id FOREIGN KEY (card_id) REFERENCES tbl_flashcard (card_id) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE tbl_saved_flashcard ADD CONSTRAINT fk_40_member_id FOREIGN KEY (member_id) REFERENCES tbl_member (member_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE tbl_saved_flashcard ADD CONSTRAINT fk_40_card_id FOREIGN KEY (card_id) REFERENCES tbl_flashcard (card_id) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE tbl_chat ADD CONSTRAINT ck_41_1 CHECK (topic_code IN ('VILLAGE_NEWS','FRIEND_STORY','STUDY_QUESTION','WORRIES'));
ALTER TABLE tbl_chat ADD CONSTRAINT ck_41_2 CHECK (answer_state IN ('PROCESSING','SUCCEEDED','FAILED'));
ALTER TABLE tbl_chat ADD CONSTRAINT ck_41_3 CHECK (auto_retry_count BETWEEN 0 AND 3);
ALTER TABLE tbl_chat ADD CONSTRAINT ck_41_4 CHECK ((answer_state = 'SUCCEEDED') = (assistant_message IS NOT NULL));
ALTER TABLE tbl_chat ADD CONSTRAINT fk_41_daughter_id FOREIGN KEY (daughter_id) REFERENCES tbl_daughter (daughter_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE tbl_chat ADD CONSTRAINT fk_41_emotion_assessment_id FOREIGN KEY (emotion_assessment_id) REFERENCES tbl_emotion_assessment (emotion_assessment_id) ON DELETE SET NULL ON UPDATE RESTRICT;

ALTER TABLE tbl_rest_chat ADD CONSTRAINT fk_42_chat_id FOREIGN KEY (chat_id) REFERENCES tbl_chat (chat_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE tbl_rest_chat ADD CONSTRAINT fk_42_slot_id FOREIGN KEY (slot_id) REFERENCES tbl_action_slot (slot_id) ON DELETE CASCADE ON UPDATE RESTRICT;

ALTER TABLE tbl_chat_evidence ADD CONSTRAINT fk_43_chat_id FOREIGN KEY (chat_id) REFERENCES tbl_chat (chat_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE tbl_chat_evidence ADD CONSTRAINT fk_43_locator_id FOREIGN KEY (locator_id) REFERENCES tbl_source_locator (locator_id) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE tbl_festival ADD CONSTRAINT ck_44_1 CHECK (game_year BETWEEN 1 AND 6);
ALTER TABLE tbl_festival ADD CONSTRAINT ck_44_2 CHECK (event_kind IN ('SPEED_BINGO','PINPOINT','SPEED_BELL','WORD_PUZZLE'));
ALTER TABLE tbl_festival ADD CONSTRAINT ck_44_3 CHECK (festival_state IN ('PENDING','IN_PROGRESS','COMPLETED','SKIPPED','RUNAWAY_ABSENT'));
ALTER TABLE tbl_festival ADD CONSTRAINT ck_44_4 CHECK (content_state IN ('PENDING','PROCESSING','COMPLETED','FAILED'));
ALTER TABLE tbl_festival ADD CONSTRAINT ck_44_5 CHECK (content_retry_count BETWEEN 0 AND 3);
ALTER TABLE tbl_festival ADD CONSTRAINT ck_44_6 CHECK (content_failure_step IN ('SCOPE_LOOKUP','GENERATION','VALIDATION'));
ALTER TABLE tbl_festival ADD CONSTRAINT ck_44_7 CHECK ((festival_state IN ('PENDING','SKIPPED','RUNAWAY_ABSENT') AND event_kind IS NULL AND content_state IS NULL) OR (festival_state IN ('IN_PROGRESS','COMPLETED') AND event_kind IS NOT NULL));
ALTER TABLE tbl_festival ADD CONSTRAINT fk_44_daughter_id FOREIGN KEY (daughter_id) REFERENCES tbl_daughter (daughter_id) ON DELETE CASCADE ON UPDATE RESTRICT;

ALTER TABLE tbl_festival_opponent ADD CONSTRAINT ck_45_1 CHECK (btrim(display_name) <> '');

ALTER TABLE tbl_festival_entrant ADD CONSTRAINT ck_46_1 CHECK (seed_no BETWEEN 1 AND 8);
ALTER TABLE tbl_festival_entrant ADD CONSTRAINT fk_46_festival_id FOREIGN KEY (festival_id) REFERENCES tbl_festival (festival_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE tbl_festival_entrant ADD CONSTRAINT fk_46_opponent_id FOREIGN KEY (opponent_id) REFERENCES tbl_festival_opponent (opponent_id) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE tbl_festival_match ADD CONSTRAINT ck_47_1 CHECK ((bracket_round = 'QUARTERFINAL' AND position_no BETWEEN 1 AND 4) OR (bracket_round = 'SEMIFINAL' AND position_no BETWEEN 1 AND 2) OR (bracket_round = 'FINAL' AND position_no = 1));
ALTER TABLE tbl_festival_match ADD CONSTRAINT ck_47_2 CHECK (match_state IN ('IN_PROGRESS','COMPLETED','CANCELLED'));
ALTER TABLE tbl_festival_match ADD CONSTRAINT fk_47_festival_id FOREIGN KEY (festival_id) REFERENCES tbl_festival (festival_id) ON DELETE CASCADE ON UPDATE RESTRICT;

ALTER TABLE tbl_festival_match_side ADD CONSTRAINT ck_48_1 CHECK (side_no IN (1,2));
ALTER TABLE tbl_festival_match_side ADD CONSTRAINT ck_48_2 CHECK (side_result IN ('WIN','LOSE'));
ALTER TABLE tbl_festival_match_side ADD CONSTRAINT fk_48_match_id FOREIGN KEY (match_id) REFERENCES tbl_festival_match (match_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE tbl_festival_match_side ADD CONSTRAINT fk_48_entrant_id FOREIGN KEY (entrant_id) REFERENCES tbl_festival_entrant (entrant_id) ON DELETE NO ACTION ON UPDATE RESTRICT DEFERRABLE INITIALLY DEFERRED;

ALTER TABLE tbl_festival_question ADD CONSTRAINT ck_49_1 CHECK (question_no BETWEEN 1 AND 10);
ALTER TABLE tbl_festival_question ADD CONSTRAINT ck_49_2 CHECK (num_nonnulls(subtopic_id,base_question_id) = 1);
ALTER TABLE tbl_festival_question ADD CONSTRAINT ck_49_3 CHECK (base_question_id <> festival_question_id);
ALTER TABLE tbl_festival_question ADD CONSTRAINT ck_49_4 CHECK (prompt IS NULL OR btrim(prompt) <> '');
ALTER TABLE tbl_festival_question ADD CONSTRAINT fk_49_match_id FOREIGN KEY (match_id) REFERENCES tbl_festival_match (match_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE tbl_festival_question ADD CONSTRAINT fk_49_subtopic_id FOREIGN KEY (subtopic_id) REFERENCES tbl_subtopic (subtopic_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE tbl_festival_question ADD CONSTRAINT fk_49_base_question_id FOREIGN KEY (base_question_id) REFERENCES tbl_festival_question (festival_question_id) ON DELETE NO ACTION ON UPDATE RESTRICT DEFERRABLE INITIALLY DEFERRED;

ALTER TABLE tbl_festival_question_evidence ADD CONSTRAINT fk_50_festival_question_id FOREIGN KEY (festival_question_id) REFERENCES tbl_festival_question (festival_question_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE tbl_festival_question_evidence ADD CONSTRAINT fk_50_locator_id FOREIGN KEY (locator_id) REFERENCES tbl_source_locator (locator_id) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE tbl_festival_part ADD CONSTRAINT ck_51_1 CHECK (num_nonnulls(shared_match_id,festival_question_id) = 1);
ALTER TABLE tbl_festival_part ADD CONSTRAINT ck_51_2 CHECK (part_kind IN ('BINGO_CELL','CLAIM','EVIDENCE','QUESTION_CARD','ANSWER_CARD','WORD_CHIP'));
ALTER TABLE tbl_festival_part ADD CONSTRAINT ck_51_3 CHECK (part_no >= 1);
ALTER TABLE tbl_festival_part ADD CONSTRAINT ck_51_4 CHECK (btrim(display_text) <> '');
ALTER TABLE tbl_festival_part ADD CONSTRAINT fk_51_shared_match_id FOREIGN KEY (shared_match_id) REFERENCES tbl_festival_match (match_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE tbl_festival_part ADD CONSTRAINT fk_51_festival_question_id FOREIGN KEY (festival_question_id) REFERENCES tbl_festival_question (festival_question_id) ON DELETE CASCADE ON UPDATE RESTRICT;

ALTER TABLE tbl_festival_part_evidence ADD CONSTRAINT fk_52_part_id FOREIGN KEY (part_id) REFERENCES tbl_festival_part (part_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE tbl_festival_part_evidence ADD CONSTRAINT fk_52_locator_id FOREIGN KEY (locator_id) REFERENCES tbl_source_locator (locator_id) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE tbl_festival_solution ADD CONSTRAINT ck_53_1 CHECK (answer_role IN ('BINGO_CELL','WRONG_CLAIM','REBUTTAL_EVIDENCE','MATCH_CARD','BLANK_CHIP'));
ALTER TABLE tbl_festival_solution ADD CONSTRAINT ck_53_2 CHECK ((answer_role = 'BLANK_CHIP' AND answer_slot IN (1,2)) OR (answer_role <> 'BLANK_CHIP' AND answer_slot = 1));
ALTER TABLE tbl_festival_solution ADD CONSTRAINT fk_53_festival_question_id FOREIGN KEY (festival_question_id) REFERENCES tbl_festival_question (festival_question_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE tbl_festival_solution ADD CONSTRAINT fk_53_part_id FOREIGN KEY (part_id) REFERENCES tbl_festival_part (part_id) ON DELETE NO ACTION ON UPDATE RESTRICT DEFERRABLE INITIALLY DEFERRED;

ALTER TABLE tbl_festival_play ADD CONSTRAINT ck_54_1 CHECK (action_kind IN ('SUBMIT','STRIKE','PASS','TIMED_OUT'));
ALTER TABLE tbl_festival_play ADD CONSTRAINT ck_54_2 CHECK (score_delta BETWEEN -1 AND 1);
ALTER TABLE tbl_festival_play ADD CONSTRAINT ck_54_3 CHECK (reaction_ms >= 0);
ALTER TABLE tbl_festival_play ADD CONSTRAINT fk_54_festival_question_id FOREIGN KEY (festival_question_id) REFERENCES tbl_festival_question (festival_question_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE tbl_festival_play ADD CONSTRAINT fk_54_entrant_id FOREIGN KEY (entrant_id) REFERENCES tbl_festival_entrant (entrant_id) ON DELETE NO ACTION ON UPDATE RESTRICT DEFERRABLE INITIALLY DEFERRED;

ALTER TABLE tbl_festival_play_choice ADD CONSTRAINT ck_55_1 CHECK (choice_role IN ('BINGO_CELL','WRONG_CLAIM','REBUTTAL_EVIDENCE','BLANK_CHIP'));
ALTER TABLE tbl_festival_play_choice ADD CONSTRAINT ck_55_2 CHECK ((choice_role = 'BLANK_CHIP' AND choice_slot IN (1,2)) OR (choice_role <> 'BLANK_CHIP' AND choice_slot = 1));
ALTER TABLE tbl_festival_play_choice ADD CONSTRAINT fk_55_play_id FOREIGN KEY (play_id) REFERENCES tbl_festival_play (play_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE tbl_festival_play_choice ADD CONSTRAINT fk_55_part_id FOREIGN KEY (part_id) REFERENCES tbl_festival_part (part_id) ON DELETE NO ACTION ON UPDATE RESTRICT DEFERRABLE INITIALLY DEFERRED;

ALTER TABLE tbl_festival_rank_rule ADD CONSTRAINT ck_56_1 CHECK (place_code IN ('WINNER','RUNNER_UP','SEMIFINALIST','QUARTERFINALIST'));
ALTER TABLE tbl_festival_rank_rule ADD CONSTRAINT ck_56_2 CHECK (grade_code IN ('S','A','B','C'));
ALTER TABLE tbl_festival_rank_rule ADD CONSTRAINT ck_56_3 CHECK (stat_bonus >= 0);
ALTER TABLE tbl_festival_rank_rule ADD CONSTRAINT ck_56_4 CHECK (gold_bonus >= 0);

ALTER TABLE tbl_festival_result ADD CONSTRAINT ck_57_1 CHECK (granted_gold >= 0);
ALTER TABLE tbl_festival_result ADD CONSTRAINT ck_57_2 CHECK (granted_stat_delta BETWEEN 0 AND 200);
ALTER TABLE tbl_festival_result ADD CONSTRAINT ck_57_3 CHECK (num_nonnulls(rewarded_at,granted_stat_delta,granted_gold) IN (0,3));
ALTER TABLE tbl_festival_result ADD CONSTRAINT fk_57_festival_id FOREIGN KEY (festival_id) REFERENCES tbl_festival (festival_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE tbl_festival_result ADD CONSTRAINT fk_57_rank_rule_id FOREIGN KEY (rank_rule_id) REFERENCES tbl_festival_rank_rule (rank_rule_id) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE tbl_item ADD CONSTRAINT ck_58_1 CHECK (category_code IN ('SNACK','FURNITURE','HAIR','OUTFIT','BUNDLE','FUNCTION_TICKET'));
ALTER TABLE tbl_item ADD CONSTRAINT ck_58_2 CHECK ((category_code = 'FUNCTION_TICKET') = (item_code IN ('STRESS_SHIELD','HINT_TICKET','NICKNAME_CHANGE','PROGRESS_RESET','CAREER_PREVIEW')));

ALTER TABLE tbl_snack_effect ADD CONSTRAINT ck_59_1 CHECK (stress_relief BETWEEN 0 AND 200);
ALTER TABLE tbl_snack_effect ADD CONSTRAINT ck_59_2 CHECK (affection_gain BETWEEN 0 AND 100);
ALTER TABLE tbl_snack_effect ADD CONSTRAINT fk_59_item_id FOREIGN KEY (item_id) REFERENCES tbl_item (item_id) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE tbl_shop_offer ADD CONSTRAINT ck_60_1 CHECK (shop_code IN ('GENERAL','RANDOM'));
ALTER TABLE tbl_shop_offer ADD CONSTRAINT ck_60_2 CHECK (currency_code IN ('GOLD','KRW'));
ALTER TABLE tbl_shop_offer ADD CONSTRAINT ck_60_3 CHECK (offered_price >= 0);
ALTER TABLE tbl_shop_offer ADD CONSTRAINT ck_60_4 CHECK (visible_until IS NULL OR visible_from IS NULL OR visible_until > visible_from);
ALTER TABLE tbl_shop_offer ADD CONSTRAINT fk_60_item_id FOREIGN KEY (item_id) REFERENCES tbl_item (item_id) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE tbl_inventory ADD CONSTRAINT ck_61_1 CHECK (quantity >= 0);
ALTER TABLE tbl_inventory ADD CONSTRAINT fk_61_member_id FOREIGN KEY (member_id) REFERENCES tbl_member (member_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE tbl_inventory ADD CONSTRAINT fk_61_item_id FOREIGN KEY (item_id) REFERENCES tbl_item (item_id) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE tbl_purchase ADD CONSTRAINT ck_62_1 CHECK (quantity > 0);
ALTER TABLE tbl_purchase ADD CONSTRAINT ck_62_2 CHECK (cash_paid_amount >= 0);
ALTER TABLE tbl_purchase ADD CONSTRAINT ck_62_3 CHECK (gold_paid_amount >= 0);
ALTER TABLE tbl_purchase ADD CONSTRAINT ck_62_4 CHECK (num_nonnulls(cash_paid_amount,gold_paid_amount) = 1);
ALTER TABLE tbl_purchase ADD CONSTRAINT fk_62_member_id FOREIGN KEY (member_id) REFERENCES tbl_member (member_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE tbl_purchase ADD CONSTRAINT fk_62_offer_id FOREIGN KEY (offer_id) REFERENCES tbl_shop_offer (offer_id) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE tbl_bundle_pool_item ADD CONSTRAINT fk_63_bundle_item_id FOREIGN KEY (bundle_item_id) REFERENCES tbl_item (item_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE tbl_bundle_pool_item ADD CONSTRAINT fk_63_candidate_item_id FOREIGN KEY (candidate_item_id) REFERENCES tbl_item (item_id) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE tbl_bundle_draw ADD CONSTRAINT ck_64_1 CHECK (draw_no >= 1);
ALTER TABLE tbl_bundle_draw ADD CONSTRAINT ck_64_2 CHECK (probability_at_draw > 0 AND probability_at_draw <= 1);
ALTER TABLE tbl_bundle_draw ADD CONSTRAINT fk_64_purchase_id FOREIGN KEY (purchase_id) REFERENCES tbl_purchase (purchase_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE tbl_bundle_draw ADD CONSTRAINT fk_64_reward_item_id FOREIGN KEY (reward_item_id) REFERENCES tbl_item (item_id) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE tbl_item_use ADD CONSTRAINT ck_65_1 CHECK (used_quantity > 0);
ALTER TABLE tbl_item_use ADD CONSTRAINT fk_65_inventory_id FOREIGN KEY (inventory_id) REFERENCES tbl_inventory (inventory_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE tbl_item_use ADD CONSTRAINT fk_65_target_daughter_id FOREIGN KEY (target_daughter_id) REFERENCES tbl_daughter (daughter_id) ON DELETE SET NULL ON UPDATE RESTRICT;
ALTER TABLE tbl_item_use ADD CONSTRAINT fk_65_target_progress_id FOREIGN KEY (target_progress_id) REFERENCES tbl_subject_progress (progress_id) ON DELETE SET NULL ON UPDATE RESTRICT;

ALTER TABLE tbl_room_placement ADD CONSTRAINT ck_66_1 CHECK (spot_code IN ('WINDOW','DESK','WALL','FLOOR','BEDSIDE','SHELF'));
ALTER TABLE tbl_room_placement ADD CONSTRAINT fk_66_member_id FOREIGN KEY (member_id) REFERENCES tbl_member (member_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE tbl_room_placement ADD CONSTRAINT fk_66_item_id FOREIGN KEY (item_id) REFERENCES tbl_item (item_id) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE tbl_appearance_image ADD CONSTRAINT ck_67_1 CHECK (growth_stage IN (12,14,16));
ALTER TABLE tbl_appearance_image ADD CONSTRAINT fk_67_item_id FOREIGN KEY (item_id) REFERENCES tbl_item (item_id) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE tbl_daughter_worn_item ADD CONSTRAINT fk_68_daughter_id FOREIGN KEY (daughter_id) REFERENCES tbl_daughter (daughter_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE tbl_daughter_worn_item ADD CONSTRAINT fk_68_hair_item_id FOREIGN KEY (hair_item_id) REFERENCES tbl_item (item_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE tbl_daughter_worn_item ADD CONSTRAINT fk_68_outfit_item_id FOREIGN KEY (outfit_item_id) REFERENCES tbl_item (item_id) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE tbl_ranking_group ADD CONSTRAINT ck_69_1 CHECK (EXTRACT(DAY FROM ranking_month) = 1);
ALTER TABLE tbl_ranking_group ADD CONSTRAINT ck_69_2 CHECK (tier_code IN ('BRONZE','SILVER','GOLD','PLATINUM','DIAMOND'));
ALTER TABLE tbl_ranking_group ADD CONSTRAINT ck_69_3 CHECK (group_no >= 1);

ALTER TABLE tbl_ranking_entry ADD CONSTRAINT ck_70_1 CHECK (EXTRACT(DAY FROM ranking_month) = 1);
ALTER TABLE tbl_ranking_entry ADD CONSTRAINT ck_70_2 CHECK (published_score >= 0);
ALTER TABLE tbl_ranking_entry ADD CONSTRAINT fk_70_member_id FOREIGN KEY (member_id) REFERENCES tbl_member (member_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE tbl_ranking_entry ADD CONSTRAINT fk_70_ranking_group_id FOREIGN KEY (ranking_group_id, ranking_month) REFERENCES public.tbl_ranking_group (ranking_group_id, ranking_month) ON DELETE CASCADE;

ALTER TABLE tbl_debug_adjustment ADD CONSTRAINT ck_71_1 CHECK (field_code IN ('YEAR_MONTH','STAT_INJECTION','KNOWLEDGE','LOGIC','AGILITY','SENSITIVITY','AFFECTION','STRESS','GOLD','RUNAWAY_JUDGE','ENDING_JUDGE','FESTIVAL_RUN'));
ALTER TABLE tbl_debug_adjustment ADD CONSTRAINT fk_71_daughter_id FOREIGN KEY (daughter_id) REFERENCES tbl_daughter (daughter_id) ON DELETE CASCADE ON UPDATE RESTRICT;


-- 조건부 고유성: 유효 세션, 초기화, 가출, 수확제 승자 및 중복 진행.
CREATE UNIQUE INDEX uq_session_active ON tbl_session(member_id) WHERE revoked_at IS NULL;
CREATE UNIQUE INDEX uq_withdrawal_pending ON tbl_withdrawal(member_id) WHERE cancelled_at IS NULL;
CREATE UNIQUE INDEX uq_daughter_active ON tbl_daughter(member_id) WHERE lifecycle_state IN ('RAISING','RUNAWAY');
CREATE UNIQUE INDEX uq_runaway_open ON tbl_runaway(daughter_id) WHERE returned_at IS NULL;
CREATE UNIQUE INDEX uq_reset_week ON tbl_daughter_reset(member_id, date_trunc('week', (reset_at AT TIME ZONE 'Asia/Seoul') - interval '4 days'));
CREATE UNIQUE INDEX uq_question_correct_option ON tbl_question_option(question_id) WHERE is_correct;
CREATE UNIQUE INDEX uq_slot_correct_option ON tbl_slot_option(slot_question_id) WHERE correct_at_issue;
CREATE UNIQUE INDEX uq_slot_submit_key ON tbl_slot_question(slot_id, (erd_metadata(grading_basis)->>'submissionRequestId')) WHERE COALESCE(erd_metadata(grading_basis)->>'submissionRequestId','') <> '';
CREATE UNIQUE INDEX uq_extra_question_success ON tbl_source_processing_attempt((erd_metadata(validation_result)->>'requestId')) WHERE stage_code = 'CONTENT_GENERATION' AND erd_metadata(validation_result)->>'purpose' = 'EXTRA_QUESTION' AND status_code = 'COMPLETED';
CREATE UNIQUE INDEX uq_extra_question_open ON tbl_source_processing_attempt((erd_metadata(validation_result)->>'requestId')) WHERE stage_code = 'CONTENT_GENERATION' AND erd_metadata(validation_result)->>'purpose' = 'EXTRA_QUESTION' AND status_code IN ('PENDING','PROCESSING');
CREATE UNIQUE INDEX uq_festival_daughter ON tbl_festival_entrant(festival_id) WHERE opponent_id IS NULL;
CREATE UNIQUE INDEX uq_festival_match_win ON tbl_festival_match_side(match_id) WHERE side_result = 'WIN';
CREATE UNIQUE INDEX uq_festival_part_shared ON tbl_festival_part(shared_match_id, part_kind, part_no) WHERE shared_match_id IS NOT NULL;
CREATE UNIQUE INDEX uq_festival_part_question ON tbl_festival_part(festival_question_id, part_kind, part_no) WHERE festival_question_id IS NOT NULL;

-- 소유권 및 같은 자료에 속하는지 확인. 외래키 하나로 검증할 수 없는 교차 관계.
CREATE FUNCTION source_of_progress(p_id bigint) RETURNS bigint
LANGUAGE sql STABLE AS $$
    SELECT m.source_id FROM tbl_subject_progress p
    JOIN tbl_member_material m ON m.material_id = p.material_id
    WHERE p.progress_id = p_id
$$;
CREATE FUNCTION member_of_progress(p_id bigint) RETURNS bigint
LANGUAGE sql STABLE AS $$
    SELECT m.member_id FROM tbl_subject_progress p
    JOIN tbl_member_material m ON m.material_id = p.material_id
    WHERE p.progress_id = p_id
$$;
CREATE FUNCTION source_of_topic(t_id bigint) RETURNS bigint
LANGUAGE sql STABLE AS $$ SELECT source_id FROM tbl_subtopic WHERE subtopic_id = t_id $$;
CREATE FUNCTION source_of_locator(l_id bigint) RETURNS bigint
LANGUAGE sql STABLE AS $$ SELECT source_id FROM tbl_source_locator WHERE locator_id = l_id $$;
CREATE FUNCTION member_of_slot(s_id bigint) RETURNS bigint
LANGUAGE sql STABLE AS $$
    SELECT d.member_id FROM tbl_action_slot s
    JOIN tbl_month_plan p ON p.month_plan_id=s.month_plan_id
    JOIN tbl_daughter d ON d.daughter_id=p.daughter_id WHERE s.slot_id=s_id
$$;
CREATE FUNCTION ensure_learning_relations() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE expected_source bigint; actual_source bigint; expected_member bigint;
BEGIN
    CASE TG_TABLE_NAME
    WHEN 'tbl_member_material_preset' THEN
        SELECT source_id INTO expected_source FROM tbl_member_material WHERE material_id=NEW.material_id;
        SELECT source_id INTO actual_source FROM tbl_source_preset WHERE preset_id=NEW.preset_id;
    WHEN 'tbl_subject_progress' THEN
        IF NEW.current_subtopic_id IS NULL THEN RETURN NEW; END IF;
        SELECT source_id INTO expected_source FROM tbl_member_material WHERE material_id=NEW.material_id;
        actual_source := source_of_topic(NEW.current_subtopic_id);
    WHEN 'tbl_chapter_unlock' THEN
        expected_source := source_of_progress(NEW.progress_id);
        actual_source := source_of_topic(NEW.subtopic_id);
    WHEN 'tbl_archived_note_chapter' THEN
        SELECT m.source_id INTO expected_source FROM tbl_archived_note n JOIN tbl_member_material m USING (material_id)
        WHERE n.archived_note_id=NEW.archived_note_id;
        actual_source := source_of_topic(NEW.subtopic_id);
    WHEN 'tbl_note_block_evidence' THEN
        SELECT source_of_topic(subtopic_id) INTO expected_source FROM tbl_note_block WHERE block_id=NEW.block_id;
        actual_source := source_of_locator(NEW.locator_id);
    WHEN 'tbl_question_evidence' THEN
        SELECT source_of_topic(subtopic_id) INTO expected_source FROM tbl_question WHERE question_id=NEW.question_id;
        actual_source := source_of_locator(NEW.locator_id);
    WHEN 'tbl_flashcard' THEN
        expected_source := source_of_topic(NEW.subtopic_id);
        actual_source := source_of_locator(NEW.locator_id);
    WHEN 'tbl_action_slot' THEN
        IF EXISTS (SELECT 1 FROM tbl_month_plan WHERE month_plan_id=NEW.month_plan_id AND game_month=10) THEN
            RAISE EXCEPTION '10월에는 일반 행동칸을 만들 수 없습니다' USING ERRCODE='23514';
        END IF;
        IF NEW.progress_id IS NULL THEN RETURN NEW; END IF;
        SELECT d.member_id INTO expected_member FROM tbl_month_plan p JOIN tbl_daughter d USING(daughter_id) WHERE p.month_plan_id=NEW.month_plan_id;
        IF expected_member IS DISTINCT FROM member_of_progress(NEW.progress_id) THEN
            RAISE EXCEPTION '행동칸과 학습 진도의 회원이 다릅니다' USING ERRCODE='23514';
        END IF;
        IF NEW.start_emotion_id IS NOT NULL AND NOT EXISTS (
            SELECT 1 FROM tbl_month_plan p JOIN tbl_emotion_assessment e ON e.daughter_id=p.daughter_id
            WHERE p.month_plan_id=NEW.month_plan_id AND e.emotion_assessment_id=NEW.start_emotion_id
        ) THEN RAISE EXCEPTION '행동 시작 감정은 같은 딸의 기록이어야 합니다' USING ERRCODE='23514'; END IF;
        IF NEW.subtopic_id IS NULL THEN RETURN NEW; END IF;
        expected_source := source_of_progress(NEW.progress_id);
        actual_source := source_of_topic(NEW.subtopic_id);
    WHEN 'tbl_question' THEN
        expected_source := source_of_topic(NEW.subtopic_id);
        SELECT source_of_topic(subtopic_id) INTO actual_source FROM tbl_note_block WHERE block_id=NEW.hint_block_id;
        IF EXISTS (SELECT 1 FROM unnest(NEW.concept_keys) k WHERE NOT EXISTS (
            SELECT 1 FROM tbl_subtopic_concept c WHERE c.subtopic_id=NEW.subtopic_id AND c.concept_key=k
        )) THEN RAISE EXCEPTION '소주제에 등록되지 않은 개념 키' USING ERRCODE='23514'; END IF;
        IF NEW.base_question_id IS NOT NULL AND NOT EXISTS (
            SELECT 1 FROM tbl_question q WHERE q.question_id=NEW.base_question_id
            AND q.subtopic_id=NEW.subtopic_id AND q.question_kind=NEW.question_kind
        ) THEN RAISE EXCEPTION '심화 원문항의 소주제·유형 불일치' USING ERRCODE='23514'; END IF;
    WHEN 'tbl_source_processing_attempt' THEN
        IF NEW.stage_code <> 'CONTENT_GENERATION' OR
           (erd_metadata(NEW.validation_result)->>'purpose') IS DISTINCT FROM 'EXTRA_QUESTION' THEN RETURN NEW; END IF;
        expected_source := NEW.source_id;
        IF COALESCE(erd_metadata(NEW.validation_result)->>'requestId','') = '' OR
           COALESCE(erd_metadata(NEW.validation_result)->>'subjectiveKind','') NOT IN ('DEFINITION','APPLICATION','COMPARISON') OR
           COALESCE(erd_metadata(NEW.validation_result)->>'subtopicId','') !~ '^[0-9]+$' THEN
            RAISE EXCEPTION '추가 출제 요청 정보가 없습니다' USING ERRCODE='23514';
        END IF;
        actual_source := source_of_topic((erd_metadata(NEW.validation_result)->>'subtopicId')::bigint);
        IF NOT EXISTS (SELECT 1 FROM tbl_subtopic_concept
            WHERE subtopic_id=(erd_metadata(NEW.validation_result)->>'subtopicId')::bigint
              AND concept_key=erd_metadata(NEW.validation_result)->>'conceptKey') THEN
            RAISE EXCEPTION '추가 출제 개념 불일치' USING ERRCODE='23514';
        END IF;
        IF NEW.status_code='COMPLETED' AND NOT EXISTS (
            SELECT 1 FROM tbl_question q
            WHERE q.question_id::text=erd_metadata(NEW.validation_result)->>'generatedQuestionId'
              AND q.subtopic_id=(erd_metadata(NEW.validation_result)->>'subtopicId')::bigint
              AND q.subjective_kind=erd_metadata(NEW.validation_result)->>'subjectiveKind'
              AND (erd_metadata(NEW.validation_result)->>'conceptKey')=ANY(q.concept_keys)
        ) THEN RAISE EXCEPTION '추가 생성 성공 문항과 요청 불일치' USING ERRCODE='23514';
        END IF;
    ELSE RAISE EXCEPTION '등록되지 않은 검증 테이블';
    END CASE;
    IF expected_source IS DISTINCT FROM actual_source THEN
        RAISE EXCEPTION '%: 학습 자료 소속 불일치', TG_TABLE_NAME USING ERRCODE='23514';
    END IF;
    RETURN NEW;
END $$;

CREATE FUNCTION ensure_slot_content() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE slot_topic bigint; slot_kind text; item_topic bigint; item_kind text;
BEGIN
    SELECT subtopic_id, activity_type INTO slot_topic, slot_kind FROM tbl_action_slot WHERE slot_id=NEW.slot_id;
    IF TG_TABLE_NAME='tbl_slot_question' THEN
        IF slot_kind NOT IN ('TIMED_OX','MULTIPLE_CHOICE','WRITTEN_ANSWER') THEN
            RAISE EXCEPTION '채점형 퀴즈 행동칸에만 실제 출제를 연결합니다' USING ERRCODE='23514';
        END IF;
        IF NEW.original_question_id IS NOT NULL THEN
            SELECT subtopic_id, question_kind INTO item_topic, item_kind FROM tbl_question WHERE question_id=NEW.original_question_id;
            IF slot_topic IS DISTINCT FROM item_topic OR slot_kind IS DISTINCT FROM item_kind THEN
                RAISE EXCEPTION '실제 출제의 소주제 또는 유형이 행동칸과 다릅니다' USING ERRCODE='23514';
            END IF;
        END IF;
        IF (slot_kind='WRITTEN_ANSWER' AND NEW.question_no<>1)
            OR (slot_kind<>'WRITTEN_ANSWER' AND NEW.written_answer IS NOT NULL)
            OR (slot_kind<>'TIMED_OX' AND NEW.truth_value IS NOT NULL)
            OR (slot_kind<>'MULTIPLE_CHOICE' AND NEW.selected_slot_option_id IS NOT NULL) THEN
            RAISE EXCEPTION '답안 타입 또는 문항 순번 오류' USING ERRCODE='23514';
        END IF;
    ELSE
        SELECT subtopic_id INTO item_topic FROM tbl_flashcard WHERE card_id=NEW.card_id;
        IF slot_kind<>'FLASHCARD' OR slot_topic IS DISTINCT FROM item_topic THEN
            RAISE EXCEPTION '플래시카드와 행동칸 유형·소주제 불일치' USING ERRCODE='23514';
        END IF;
    END IF;
    RETURN NEW;
END $$;

CREATE FUNCTION ensure_festival_relations() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE expected_festival bigint; actual_festival bigint; expected_match bigint; actual_match bigint;
DECLARE expected_question bigint; part_question bigint; actual_part_kind text; expected_role text;
BEGIN
    IF TG_TABLE_NAME='tbl_festival_match_side' THEN
        SELECT festival_id INTO expected_festival FROM tbl_festival_match WHERE match_id=NEW.match_id;
        SELECT festival_id INTO actual_festival FROM tbl_festival_entrant WHERE entrant_id=NEW.entrant_id;
    ELSIF TG_TABLE_NAME='tbl_festival_play' THEN
        SELECT m.festival_id,q.match_id INTO expected_festival,expected_match FROM tbl_festival_question q JOIN tbl_festival_match m USING(match_id) WHERE q.festival_question_id=NEW.festival_question_id;
        SELECT festival_id INTO actual_festival FROM tbl_festival_entrant WHERE entrant_id=NEW.entrant_id;
        IF NOT EXISTS (SELECT 1 FROM tbl_festival_match_side WHERE match_id=expected_match AND entrant_id=NEW.entrant_id) THEN
            RAISE EXCEPTION '참가자는 해당 경기의 실제 참가자여야 합니다' USING ERRCODE='23514';
        END IF;
    ELSE
        IF TG_TABLE_NAME='tbl_festival_solution' THEN
            expected_question:=NEW.festival_question_id; expected_role:=NEW.answer_role;
        ELSE
            SELECT festival_question_id INTO expected_question FROM tbl_festival_play WHERE play_id=NEW.play_id;
            expected_role:=NEW.choice_role;
        END IF;
        SELECT match_id INTO expected_match FROM tbl_festival_question WHERE festival_question_id=expected_question;
        SELECT COALESCE(p.shared_match_id,q.match_id),p.festival_question_id,p.part_kind
        INTO actual_match,part_question,actual_part_kind FROM tbl_festival_part p
        LEFT JOIN tbl_festival_question q ON q.festival_question_id=p.festival_question_id WHERE p.part_id=NEW.part_id;
        IF expected_match IS DISTINCT FROM actual_match OR (part_question IS NOT NULL AND part_question<>expected_question) THEN
            RAISE EXCEPTION '다른 경기·문항의 구성요소를 참조했습니다' USING ERRCODE='23514';
        END IF;
        IF actual_part_kind IS DISTINCT FROM (CASE expected_role WHEN 'WRONG_CLAIM' THEN 'CLAIM' WHEN 'REBUTTAL_EVIDENCE' THEN 'EVIDENCE' WHEN 'MATCH_CARD' THEN 'ANSWER_CARD' WHEN 'BLANK_CHIP' THEN 'WORD_CHIP' ELSE 'BINGO_CELL' END) THEN
            RAISE EXCEPTION '수확제 정답·선택 역할과 요소 유형 불일치' USING ERRCODE='23514';
        END IF;
        RETURN NEW;
    END IF;
    IF expected_festival IS DISTINCT FROM actual_festival THEN RAISE EXCEPTION '다른 수확제 참가자' USING ERRCODE='23514'; END IF;
    RETURN NEW;
END $$;

CREATE FUNCTION ensure_item_relations() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE category text; code text; owned integer; placement_count integer; owner_id bigint;
BEGIN
    CASE TG_TABLE_NAME
    WHEN 'tbl_snack_effect' THEN
        IF NOT EXISTS (SELECT 1 FROM tbl_item WHERE item_id=NEW.item_id AND category_code='SNACK') THEN
            RAISE EXCEPTION '간식 효과는 간식만 허용' USING ERRCODE='23514';
        END IF;
    WHEN 'tbl_bundle_pool_item' THEN
        IF NOT EXISTS (SELECT 1 FROM tbl_item WHERE item_id=NEW.bundle_item_id AND category_code='BUNDLE')
           OR NOT EXISTS (SELECT 1 FROM tbl_item WHERE item_id=NEW.candidate_item_id AND category_code IN ('SNACK','HAIR','OUTFIT')) THEN
            RAISE EXCEPTION '보따리·추첨 후보 유형 오류' USING ERRCODE='23514';
        END IF;
    WHEN 'tbl_appearance_image' THEN
        IF NOT EXISTS (SELECT 1 FROM tbl_item WHERE item_id=NEW.item_id AND category_code IN ('HAIR','OUTFIT')) THEN
            RAISE EXCEPTION '외형 이미지는 헤어·의상만 허용' USING ERRCODE='23514';
        END IF;
    WHEN 'tbl_room_placement' THEN
        PERFORM 1 FROM tbl_member WHERE member_id=NEW.member_id FOR UPDATE;
        SELECT i.quantity INTO owned FROM tbl_inventory i JOIN tbl_item x USING(item_id)
            WHERE i.member_id=NEW.member_id AND i.item_id=NEW.item_id AND x.category_code='FURNITURE';
        SELECT count(*) INTO placement_count FROM tbl_room_placement WHERE member_id=NEW.member_id AND item_id=NEW.item_id AND spot_code<>NEW.spot_code;
        IF COALESCE(owned,0)<=placement_count THEN RAISE EXCEPTION '미보유 또는 수량을 초과한 가구' USING ERRCODE='23514'; END IF;
    WHEN 'tbl_daughter_worn_item' THEN
        SELECT member_id INTO owner_id FROM tbl_daughter WHERE daughter_id=NEW.daughter_id;
        IF NEW.hair_item_id IS NOT NULL AND NOT EXISTS (
            SELECT 1 FROM tbl_inventory i JOIN tbl_item x USING(item_id)
            WHERE i.member_id=owner_id AND i.item_id=NEW.hair_item_id AND i.quantity>0 AND x.category_code='HAIR'
        ) THEN RAISE EXCEPTION '보유한 헤어만 착용할 수 있습니다' USING ERRCODE='23514'; END IF;
        IF NEW.outfit_item_id IS NOT NULL AND NOT EXISTS (
            SELECT 1 FROM tbl_inventory i JOIN tbl_item x USING(item_id)
            WHERE i.member_id=owner_id AND i.item_id=NEW.outfit_item_id AND i.quantity>0 AND x.category_code='OUTFIT'
        ) THEN RAISE EXCEPTION '보유한 의상만 착용할 수 있습니다' USING ERRCODE='23514'; END IF;
    WHEN 'tbl_item_use' THEN
        SELECT i.member_id,x.category_code,x.item_code INTO owner_id,category,code FROM tbl_inventory i JOIN tbl_item x USING(item_id) WHERE i.inventory_id=NEW.inventory_id;
        IF NEW.target_daughter_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM tbl_daughter WHERE daughter_id=NEW.target_daughter_id AND member_id=owner_id) THEN
            RAISE EXCEPTION '아이템 사용 대상의 소유자가 다릅니다' USING ERRCODE='23514';
        END IF;
        IF NEW.target_progress_id IS NOT NULL AND (code<>'PROGRESS_RESET' OR member_of_progress(NEW.target_progress_id) IS DISTINCT FROM owner_id) THEN
            RAISE EXCEPTION '진도 초기화 대상 과목 오류' USING ERRCODE='23514';
        END IF;
        IF TG_OP='INSERT' AND code='PROGRESS_RESET' AND NEW.target_progress_id IS NULL THEN RAISE EXCEPTION '진도 초기화 대상 필수' USING ERRCODE='23514'; END IF;
        IF category='SNACK' AND NEW.used_quantity<>1 THEN RAISE EXCEPTION '간식은 한 번에 1개만 사용' USING ERRCODE='23514'; END IF;
    ELSE RAISE EXCEPTION '등록되지 않은 아이템 테이블';
    END CASE;
    RETURN NEW;
END $$;
CREATE TRIGGER trg_learning_member_material_preset BEFORE INSERT OR UPDATE ON tbl_member_material_preset FOR EACH ROW EXECUTE FUNCTION ensure_learning_relations();
CREATE TRIGGER trg_learning_subject_progress BEFORE INSERT OR UPDATE ON tbl_subject_progress FOR EACH ROW EXECUTE FUNCTION ensure_learning_relations();
CREATE TRIGGER trg_learning_chapter_unlock BEFORE INSERT OR UPDATE ON tbl_chapter_unlock FOR EACH ROW EXECUTE FUNCTION ensure_learning_relations();
CREATE TRIGGER trg_learning_archived_note_chapter BEFORE INSERT OR UPDATE ON tbl_archived_note_chapter FOR EACH ROW EXECUTE FUNCTION ensure_learning_relations();
CREATE TRIGGER trg_learning_note_block_evidence BEFORE INSERT OR UPDATE ON tbl_note_block_evidence FOR EACH ROW EXECUTE FUNCTION ensure_learning_relations();
CREATE TRIGGER trg_learning_question_evidence BEFORE INSERT OR UPDATE ON tbl_question_evidence FOR EACH ROW EXECUTE FUNCTION ensure_learning_relations();
CREATE TRIGGER trg_learning_flashcard BEFORE INSERT OR UPDATE ON tbl_flashcard FOR EACH ROW EXECUTE FUNCTION ensure_learning_relations();
CREATE TRIGGER trg_learning_action_slot BEFORE INSERT OR UPDATE ON tbl_action_slot FOR EACH ROW EXECUTE FUNCTION ensure_learning_relations();
CREATE TRIGGER trg_learning_question BEFORE INSERT OR UPDATE ON tbl_question FOR EACH ROW EXECUTE FUNCTION ensure_learning_relations();
CREATE TRIGGER trg_learning_source_processing_attempt BEFORE INSERT OR UPDATE ON tbl_source_processing_attempt FOR EACH ROW EXECUTE FUNCTION ensure_learning_relations();
CREATE TRIGGER trg_slot_slot_question BEFORE INSERT OR UPDATE ON tbl_slot_question FOR EACH ROW EXECUTE FUNCTION ensure_slot_content();
CREATE TRIGGER trg_slot_slot_flashcard BEFORE INSERT OR UPDATE ON tbl_slot_flashcard FOR EACH ROW EXECUTE FUNCTION ensure_slot_content();
CREATE TRIGGER trg_festival_match_side BEFORE INSERT OR UPDATE ON tbl_festival_match_side FOR EACH ROW EXECUTE FUNCTION ensure_festival_relations();
CREATE TRIGGER trg_festival_play BEFORE INSERT OR UPDATE ON tbl_festival_play FOR EACH ROW EXECUTE FUNCTION ensure_festival_relations();
CREATE TRIGGER trg_festival_solution BEFORE INSERT OR UPDATE ON tbl_festival_solution FOR EACH ROW EXECUTE FUNCTION ensure_festival_relations();
CREATE TRIGGER trg_festival_play_choice BEFORE INSERT OR UPDATE ON tbl_festival_play_choice FOR EACH ROW EXECUTE FUNCTION ensure_festival_relations();
CREATE TRIGGER trg_snack_effect BEFORE INSERT OR UPDATE ON tbl_snack_effect FOR EACH ROW EXECUTE FUNCTION ensure_item_relations();
CREATE TRIGGER trg_bundle_pool_item BEFORE INSERT OR UPDATE ON tbl_bundle_pool_item FOR EACH ROW EXECUTE FUNCTION ensure_item_relations();
CREATE TRIGGER trg_appearance_image BEFORE INSERT OR UPDATE ON tbl_appearance_image FOR EACH ROW EXECUTE FUNCTION ensure_item_relations();
CREATE TRIGGER trg_room_placement BEFORE INSERT OR UPDATE ON tbl_room_placement FOR EACH ROW EXECUTE FUNCTION ensure_item_relations();
CREATE TRIGGER trg_daughter_worn_item BEFORE INSERT OR UPDATE ON tbl_daughter_worn_item FOR EACH ROW EXECUTE FUNCTION ensure_item_relations();
CREATE TRIGGER trg_item_use BEFORE INSERT OR UPDATE ON tbl_item_use FOR EACH ROW EXECUTE FUNCTION ensure_item_relations();


