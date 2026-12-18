-- 07_seed_endings_advanced.sql
BEGIN;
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

INSERT INTO tbl_emotion_assessment (emotion_assessment_id, daughter_id, emotion_code, assessed_at) VALUES
    (6201, 2201, 'DEPRESSED', CURRENT_TIMESTAMP - interval '1 hour'),
    (6202, 2202, 'HAPPY', CURRENT_TIMESTAMP - interval '1 hour'),
    (6203, 2203, 'NEUTRAL', CURRENT_TIMESTAMP - interval '1 hour'),
    (6204, 2204, 'HAPPY', CURRENT_TIMESTAMP - interval '1 hour'),
    (6205, 2205, 'NEUTRAL', CURRENT_TIMESTAMP - interval '1 hour'),
    (6206, 2206, 'NEUTRAL', CURRENT_TIMESTAMP - interval '1 hour'),
    (6211, 2211, 'HAPPY', CURRENT_TIMESTAMP - interval '1 hour'),
    (6212, 2212, 'HAPPY', CURRENT_TIMESTAMP - interval '1 hour');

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
COMMIT;

