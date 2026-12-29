-- Preserve existing rows and references. Reserve the reset_all.sql IDs where available.
LOCK TABLE public.tbl_ending_catalog, public.tbl_festival_opponent, public.tbl_festival_rank_rule
    IN SHARE ROW EXCLUSIVE MODE;

CREATE TEMP TABLE v5_endings ON COMMIT DROP AS
SELECT * FROM (VALUES
    (1, 'DEMON_KING', '마왕', 'S', 0, 'PAID'),
    (2, 'QUEEN', '여왕', 'S', 1, 'PAID'),
    (3, 'ROYAL_MAGE', '왕궁마법사', 'A', 2, 'PAID'),
    (4, 'CHANCELLOR', '재상', 'A', 3, 'PAID'),
    (5, 'JUDGE', '재판관', 'B', 4, 'PAID'),
    (6, 'KNIGHT', '기사', 'C', 5, 'PAID'),
    (7, 'WRITER', '작가', 'D', 6, 'FREE'),
    (8, 'TUTOR', '가정교사', 'D', 7, 'FREE'),
    (9, 'FARMER', '농부', 'E', 8, 'FREE'),
    (10, 'UNEMPLOYED', '무직', 'F', 9, 'FREE')
) AS seed (ending_id, ending_code, ending_name, grade_code, priority, access_code);

WITH missing AS (
    SELECT seed.*, existing.ending_id IS NOT NULL AS occupied
    FROM v5_endings seed
    LEFT JOIN public.tbl_ending_catalog existing USING (ending_id)
    WHERE NOT EXISTS (
        SELECT 1 FROM public.tbl_ending_catalog current_row
        WHERE current_row.ending_code = seed.ending_code
    )
)
INSERT INTO public.tbl_ending_catalog (ending_id, ending_code, ending_name, grade_code, priority, access_code)
SELECT CASE WHEN occupied THEN
           GREATEST(10, (SELECT MAX(ending_id) FROM public.tbl_ending_catalog))
           + ROW_NUMBER() OVER (ORDER BY occupied DESC, ending_id)
       ELSE ending_id END,
       ending_code, ending_name, grade_code, priority, access_code
FROM missing
ON CONFLICT DO NOTHING;

CREATE TEMP TABLE v5_opponents ON COMMIT DROP AS
SELECT * FROM (VALUES
    (1, '아린'),
    (2, '루나'),
    (3, '세라'),
    (4, '유나'),
    (5, '리안'),
    (6, '노엘'),
    (7, '미라')
) AS seed (opponent_id, display_name);

WITH missing AS (
    SELECT seed.*, existing.opponent_id IS NOT NULL AS occupied
    FROM v5_opponents seed
    LEFT JOIN public.tbl_festival_opponent existing USING (opponent_id)
    WHERE NOT EXISTS (
        SELECT 1 FROM public.tbl_festival_opponent current_row
        WHERE current_row.display_name = seed.display_name
    )
)
INSERT INTO public.tbl_festival_opponent (opponent_id, display_name)
SELECT CASE WHEN occupied THEN
           GREATEST(7, (SELECT MAX(opponent_id) FROM public.tbl_festival_opponent))
           + ROW_NUMBER() OVER (ORDER BY occupied DESC, opponent_id)
       ELSE opponent_id END,
       display_name
FROM missing
ON CONFLICT DO NOTHING;

CREATE TEMP TABLE v5_rules ON COMMIT DROP AS
SELECT * FROM (VALUES
    (1, 'WINNER', 'S', 3, 600),
    (2, 'RUNNER_UP', 'A', 2, 450),
    (3, 'SEMIFINALIST', 'B', 1, 300),
    (4, 'QUARTERFINALIST', 'C', 0, 150)
) AS seed (rank_rule_id, place_code, grade_code, stat_bonus, gold_bonus);

WITH missing AS (
    SELECT seed.*, existing.rank_rule_id IS NOT NULL AS occupied
    FROM v5_rules seed
    LEFT JOIN public.tbl_festival_rank_rule existing USING (rank_rule_id)
    WHERE NOT EXISTS (
        SELECT 1 FROM public.tbl_festival_rank_rule current_row
        WHERE current_row.place_code = seed.place_code
           OR current_row.grade_code = seed.grade_code
    )
)
INSERT INTO public.tbl_festival_rank_rule (rank_rule_id, place_code, grade_code, stat_bonus, gold_bonus)
SELECT CASE WHEN occupied THEN
           GREATEST(4, (SELECT MAX(rank_rule_id) FROM public.tbl_festival_rank_rule))
           + ROW_NUMBER() OVER (ORDER BY occupied DESC, rank_rule_id)
       ELSE rank_rule_id END,
       place_code, grade_code, stat_bonus, gold_bonus
FROM missing
ON CONFLICT DO NOTHING;

-- Advance identity sequences transactionally without moving an existing sequence backwards.
DO $$
DECLARE
    target RECORD;
    seq REGCLASS;
    max_id BIGINT;
    next_id BIGINT;
BEGIN
    FOR target IN SELECT * FROM (VALUES
        ('public.tbl_ending_catalog', 'ending_id'),
        ('public.tbl_festival_opponent', 'opponent_id'),
        ('public.tbl_festival_rank_rule', 'rank_rule_id')
    ) AS ids(table_name, column_name)
    LOOP
        seq := pg_get_serial_sequence(target.table_name, target.column_name)::regclass;
        EXECUTE format('SELECT MAX(%I) FROM %s', target.column_name, target.table_name::regclass)
            INTO max_id;
        EXECUTE format('SELECT last_value + is_called::int FROM %s', seq) INTO next_id;
        IF next_id <= max_id THEN
            EXECUTE format('ALTER SEQUENCE %s RESTART WITH %s', seq, max_id + 1);
        END IF;
    END LOOP;
END $$;

-- Compare by business keys because existing foreign keys may use different IDs.
DO $$
DECLARE
    problems TEXT;
BEGIN
    IF (SELECT COUNT(*) FROM v5_endings) <> 10
       OR (SELECT COUNT(*) FROM v5_opponents) <> 7
       OR (SELECT COUNT(*) FROM v5_rules) <> 4 THEN
        RAISE EXCEPTION 'V5 expects 10 endings, 7 opponents and 4 rank rules';
    END IF;

    SELECT string_agg(issue, E'\n' ORDER BY issue) INTO problems
    FROM (
        SELECT CASE WHEN actual.ending_id IS NULL THEN format('missing ending: %s', seed.ending_code)
                    ELSE format('ending %s (name, grade, priority, access): expected %s, found %s',
                                seed.ending_code,
                                ROW(seed.ending_name, seed.grade_code, seed.priority, seed.access_code),
                                ROW(actual.ending_name, actual.grade_code, actual.priority, actual.access_code))
               END AS issue
        FROM v5_endings seed
        LEFT JOIN public.tbl_ending_catalog actual USING (ending_code)
        WHERE (actual.ending_name, actual.grade_code, actual.priority, actual.access_code)
            IS DISTINCT FROM (seed.ending_name, seed.grade_code, seed.priority, seed.access_code)

        UNION ALL
        SELECT format('missing opponent: %s', seed.display_name)
        FROM v5_opponents seed
        LEFT JOIN public.tbl_festival_opponent actual USING (display_name)
        WHERE actual.opponent_id IS NULL

        UNION ALL
        SELECT CASE WHEN actual.rank_rule_id IS NULL THEN
                        format('missing rank rule: %s (grade %s held by %s)',
                               seed.place_code, seed.grade_code, holder.place_code)
                    ELSE format('rank rule %s (grade, stat, gold): expected %s, found %s',
                                seed.place_code, ROW(seed.grade_code, seed.stat_bonus, seed.gold_bonus),
                                ROW(actual.grade_code, actual.stat_bonus, actual.gold_bonus))
               END
        FROM v5_rules seed
        LEFT JOIN public.tbl_festival_rank_rule actual USING (place_code)
        LEFT JOIN public.tbl_festival_rank_rule holder ON holder.grade_code = seed.grade_code
        WHERE (actual.grade_code, actual.stat_bonus, actual.gold_bonus)
            IS DISTINCT FROM (seed.grade_code, seed.stat_bonus, seed.gold_bonus)
    ) AS differences;

    IF problems IS NOT NULL THEN
        RAISE WARNING 'V5 reference data verification failed: %', problems;
    ELSE
        RAISE NOTICE 'V5 verified all 21 reference rows (10 endings, 7 opponents, 4 rank rules)';
    END IF;
END $$;
