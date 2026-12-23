-- REL-API-001, REL-API-002: 감정 판정 당시 게임 연차·월 보존
ALTER TABLE public.tbl_emotion_assessment
    ADD COLUMN game_year SMALLINT,
    ADD COLUMN game_month SMALLINT;

-- 기존 공통 개발용 시나리오의 판정 시점 보정.
-- 식별 가능한 더미데이터만 채우고, 알 수 없는 기존 기록은 NOT NULL 검증에서 실패시킨다.
UPDATE public.tbl_emotion_assessment AS e
SET game_year = v.game_year,
    game_month = v.game_month
FROM (VALUES
    (6002, 2002, 'NEUTRAL', 1, 1),
    (6003, 2003, 'NEUTRAL', 1, 1),
    (6004, 2004, 'NEUTRAL', 1, 9),
    (6005, 2005, 'DEPRESSED', 1, 8),
    (6006, 2006, 'NEUTRAL', 1, 1),
    (6007, 2007, 'NEUTRAL', 1, 3),
    (6008, 2008, 'NEUTRAL', 1, 9),
    (6009, 2009, 'NEUTRAL', 1, 9),
    (6010, 2010, 'NEUTRAL', 1, 9),
    (6012, 2012, 'NEUTRAL', 1, 1),
    (6013, 2013, 'NEUTRAL', 1, 1),
    (6014, 2014, 'NEUTRAL', 1, 9),
    (6015, 2015, 'NEUTRAL', 1, 9),
    (6101, 2101, 'HAPPY', 3, 2),
    (6102, 2102, 'NEUTRAL', 1, 3),
    (6103, 2103, 'NEUTRAL', 5, 1),
    (6104, 2104, 'NEUTRAL', 1, 1),
    (6106, 2106, 'NEUTRAL', 1, 1),
    (6107, 2107, 'NEUTRAL', 1, 1),
    (6201, 2201, 'DEPRESSED', 6, 11),
    (6202, 2202, 'HAPPY', 6, 11),
    (6203, 2203, 'NEUTRAL', 6, 11),
    (6204, 2204, 'HAPPY', 6, 11),
    (6205, 2205, 'NEUTRAL', 6, 11),
    (6206, 2206, 'NEUTRAL', 6, 11),
    (6207, 2207, 'NEUTRAL', 6, 11),
    (6208, 2208, 'HAPPY', 6, 11),
    (6209, 2209, 'NEUTRAL', 6, 11),
    (6210, 2210, 'NEUTRAL', 6, 11),
    (6211, 2211, 'HAPPY', 6, 11),
    (6212, 2212, 'HAPPY', 6, 11),
    (6213, 2900, 'NEUTRAL', 1, 1)
) AS v(emotion_assessment_id, daughter_id, emotion_code, game_year, game_month)
WHERE e.emotion_assessment_id = v.emotion_assessment_id
  AND e.daughter_id = v.daughter_id
  AND e.emotion_code = v.emotion_code;

ALTER TABLE public.tbl_emotion_assessment
    ALTER COLUMN game_year SET NOT NULL,
    ALTER COLUMN game_month SET NOT NULL,
    ADD CONSTRAINT ck_9_2 CHECK (game_year BETWEEN 1 AND 6),
    ADD CONSTRAINT ck_9_3 CHECK (game_month BETWEEN 1 AND 12);

COMMENT ON COLUMN public.tbl_daughter.current_game_year IS '현재 게임 연차';
COMMENT ON COLUMN public.tbl_runaway.start_game_year IS '가출 시작 게임 연차';
COMMENT ON COLUMN public.tbl_month_plan.game_year IS '게임 내 연차';
COMMENT ON COLUMN public.tbl_festival.game_year IS '게임 내 연차';
COMMENT ON COLUMN public.tbl_emotion_assessment.game_year IS '판정 당시 게임 연차';
COMMENT ON COLUMN public.tbl_emotion_assessment.game_month IS '판정 당시 게임 월';
