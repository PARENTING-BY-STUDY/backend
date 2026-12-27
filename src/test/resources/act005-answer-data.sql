-- ACT-004 공통 테스트 자료에서 두 게임의 첫 행동칸을 주관식으로 바꾼다.
-- Testcontainers 전용 DB에서 각 테스트 전에 실행한다. (ACT-API-005)
DELETE FROM tbl_slot_option
WHERE slot_question_id IN (
    SELECT slot_question_id
    FROM tbl_slot_question
    WHERE slot_id IN (4801, 4802)
);

DELETE FROM tbl_slot_question
WHERE slot_id IN (4801, 4802);

UPDATE tbl_action_slot
SET activity_type = 'WRITTEN_ANSWER'
WHERE slot_id IN (4801, 4802);

-- 원본 문항은 두 회원이 함께 사용하되 출제 건과 최초 제출 기록은 분리한다.
INSERT INTO tbl_question (
    question_id, subtopic_id, concept_keys, question_kind,
    subjective_kind, prompt, model_answer, grading_criteria,
    keywords, hint_block_id
)
VALUES (
           4907, 4501, ARRAY['source:4301:PK'], 'WRITTEN_ANSWER',
           'DEFINITION', '기본키의 역할을 설명하세요.',
           '행을 고유하게 식별한다.', '행의 고유 식별을 설명하면 정답',
           ARRAY['고유', '식별'], 4521
       );

-- 최초 채점과 장애 복구에서 같은 기준을 사용하는지 확인하기 위한 출제 기록이다.
INSERT INTO tbl_slot_question (
    slot_question_id, slot_id, original_question_id, question_no,
    prompt_at_issue, opened_at, grading_basis
)
SELECT
    item.question_id, item.slot_id, 4907, 1,
    '기본키의 역할을 설명하세요.', CURRENT_TIMESTAMP,
    '{"gradingSnapshot":{"subjectiveKind":"DEFINITION","modelAnswer":"행을 고유하게 식별한다.","gradingCriteria":"행의 고유 식별을 설명하면 정답","keywords":["고유","식별"]}}'
FROM (VALUES (4951, 4801), (4954, 4802)) AS item(question_id, slot_id);