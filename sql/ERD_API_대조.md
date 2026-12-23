# 최신 명세와 ERD 대조 결과

2026-12-18 기준으로 교체된 프로젝트의 문서와 API 상세 페이지를 읽고 작성한 SQL 설계·검수 자료입니다.

- [ERD 테이블](https://app.notion.com/p/4391e900e05c8054886ef07faccaedeb) 71개
- [최신 기능 명세서](https://app.notion.com/p/43a1e900e05c8024b1bdc90947f316d9) 73개 중 MVP 53개, 고도화 20개
- [최신 요구사항 명세서](https://app.notion.com/p/43a1e900e05c8009b393e5e0d45459a4) 79개 중 MVP 59개, 고도화 20개
- [최신 API 명세서](https://app.notion.com/p/43a1e900e05c8076a84ee06e170dd073) 105개 상세 페이지
- [기획서](https://app.notion.com/p/43a1e900e05c80358755f2707be0c378)

API의 관련 기능 ID로 분류하면 MVP 단독 73개, 고도화 단독 27개, MVP·고도화 공동 사용 5개입니다. 고도화 기능 20개가 모두 연결되어 있습니다. DBG-002, DBG-003은 기능 검증 및 밸런스 검증에 해당하며 별도 API 항목 대신 기존 API와 DB 조회를 사용합니다.

## 1. ERD 고정형 보완 처리 방식

2026-12-18 기준 ERD는 71개 테이블, 398개 컬럼이었습니다. 후속 V4에서 감정 판정 당시 게임 연차·월을 추가하여 현재 DB는 **71개 테이블, 400개 컬럼**입니다. 초기 검토에서 제안했던 임시 토큰 테이블 및 추가 컬럼은 모두 제외했습니다. 테이블의 제약조건·인덱스와 기존 TEXT/JSONB에 저장되는 데이터 형식으로 구현을 지원합니다. 다음 저장 규약은 백엔드 팀에서 맞춰야 합니다.

| 번호 | 관련 기능·API | 필요한 데이터 | 기존 구조 활용 |
|---|---|---|---|
| 1 | ACT-005, ACT-011 | AI 503 후 재접속할 때 원래 입력 및 Idempotency-Key 복원 | tbl_slot_question.written_answer, answer_state, grading_basis 의 TEXT 내 구조화 JSON |
| 2 | ACT-005, ACT-011 | 원본 문항 변경 또는 삭제와 별개로 출제 당시 채점 기준 보존 | grading_basis에 gradingSnapshot과 기존 판정 근거 basis를 함께 저장. 판정에는 이 스냅샷을 사용 |
| 3 | ACT-003, ACT-011 | O/X 8초 타이머 마감과 재접속 | opened_at에 최초 시각 저장. 서버가 opened_at + 8초로 계산. 향후 모래시계 효과가 확정되면 최초 제한시간을 기존 채점 메타데이터에 동결하거나 기존 확정 규칙에 맞게 처리 |
| 4 | AUTH-001/002, AUTH-API-004/014 | 회원 생성 전 단기 일회용 signupToken | 소셜 제공자·subject·만료·목적을 담은 서명 토큰을 서버에서 검증하고 tbl_member_auth의 제공자+subject 고유키로 가입 재사용·동시 가입 거절 |
| 5 | DOC-004/009, AI-API-008 | 주관식 유형별 생성 및 재시도 | 기존 CONTENT_GENERATION 처리 단계와 validation_result TEXT 내 purpose, requestId, 대상·유형·생성 결과를 저장 |
| 6 | SHP-007, SHP-API-003/004 | 보따리 구매 확인 버전 및 당시 확률표 | 현재 보유 상태 기반으로 확률 버전을 계산해 구매 시 비교. tbl_bundle_draw.probability_at_draw에 실제 획득 확률, tbl_member.idempotency_records에 성공 요청의 확인 버전과 확률표 저장 |

### 저장 형식 및 서버 계약

**주관식 재채점**

tbl_slot_question.grading_basis는 TEXT 그대로이며 새 코드가 기록하는 값은 아래 구조입니다. 출제 시 gradingSnapshot을 저장하고 최초 답안 기록 시 written_answer와 submissionRequestId를 함께 보존합니다. 기존 판정 근거는 basis에 남깁니다. 기존 자유 형식 TEXT도 읽을 수 있도록 서버에서 구형 값과 JSON 값을 구분합니다. RETRY_PENDING인 행은 원래 답안과 원래 키를 읽고 동일 저장 결과를 반환합니다. 답안과 채점 스냅샷은 내부 서버 데이터이며 원문 정답을 사용자 API에 노출하지 않습니다.

```json
{
  "submissionRequestId": "00000000-0000-4000-8000-000000009107",
  "gradingSnapshot": {
    "modelAnswer": "기본키는 행을 고유하게 식별한다.",
    "gradingCriteria": "고유 식별 역할을 설명하면 인정",
    "keywords": ["기본키"],
    "subjectiveKind": "DEFINITION"
  },
  "basis": null
}
```

**주관식 추가 생성**

tbl_source_processing_attempt.stage_code는 기존 CONTENT_GENERATION을 사용하고 validation_result TEXT에 아래 형식으로 기록합니다. 초기 자료 처리 완료 여부는 purpose=EXTRA_QUESTION인 시도를 제외하여 계산합니다. attempt_no는 기존 자료·단계 기준 연속 번호를 사용하며 requestId는 개별 추가 생성 요청을 구분합니다. 성공 결과의 generatedQuestionId는 JSON 값으로 저장되므로 물리 FK 대신 트리거 및 서버에서 소주제·유형·개념 일치 여부를 확인합니다. 원문 및 문제은행 삭제로 결과가 사라졌다면 새 요청 ID를 발급해 다시 생성합니다. 실패 요청만 재시도합니다.

```json
{
  "purpose": "EXTRA_QUESTION",
  "subtopicId": 2101,
  "conceptKey": "source:2001:PK",
  "subjectiveKind": "DEFINITION",
  "requestId": "fixture-extra-definition",
  "generatedQuestionId": 2801
}
```

**소셜 가입**

별도 임시 토큰 행 없이 가입 전 단기 서명 토큰을 발급합니다. 회원·인증 행을 같은 트랜잭션에서 작성하고, 제공자와 subject가 이미 존재하면 신규 가입 토큰 재사용으로 거절합니다. 위 방식은 성공 가입 이후 재사용 및 동시 가입 방지에 적합합니다. 별도 저장소 없이 발급된 개별 토큰만 즉시 취소하거나, 가입에 성공하지 않은 토큰의 사용 이력까지 기록하는 기능에는 제한이 있습니다. 현재 명세의 단기 만료 및 가입 성공 후 재사용 방지 기준에 맞춘 선택입니다. OAuth 검증 및 토큰 서명·issuer·audience·purpose·만료 확인은 백엔드에서 구현합니다.

**보따리**

확률 조회는 서버에서 현재 보유 상태에 따른 품목별 확률과 버전을 계산합니다. 구매 시 회원 행 잠금 후 현재 버전을 비교합니다. 성공한 요청의 정규화된 입력/응답 기록인 idempotency_records에 oddsVersion과 oddsSnapshot을 함께 저장합니다. 구매 및 획득 확률·성공 응답은 동일 트랜잭션에서 확정합니다. 일반 상품 구매에는 이 메타데이터가 필요하지 않습니다.

이 설계는 스키마 동결을 존중하는 대신 서버가 기존 데이터에 대한 저장 규약을 함께 관리합니다. 따라서 Spring Boot와 FastAPI의 직렬화·검증·트랜잭션 구현에서 위 계약을 반드시 사용해야 하며, 데이터가 많아지면 JSON 검색과 인덱스 유지 비용도 고려합니다. Notion 원본은 수정하지 않았습니다.

## 2. 기존 구조에서 해결하는 규칙

| 관련 데이터 | 설계 및 적용 |
|---|---|
| tbl_member, tbl_member_auth, tbl_session | 이메일·닉네임 고유성, 소셜 제공자+subject, 활성 세션 최대 1건, 비밀번호 해시, 유휴 만료는 서버 시각 기준 판정 |
| tbl_daughter, tbl_daughter_reset | 활성 회차 최대 1건, 스탯 범위, 주간(금요일 00:00 KST) 초기화 1회. 딸 관련 기록은 연계 삭제, 자료·진도·보관·금화는 회원 소유로 유지 |
| tbl_subject_progress, tbl_chapter_unlock, tbl_action_slot | 재시작 후 회원 소주제 유지, 딸별 실제 사용 행동칸 수는 완료 기록을 조회하여 계산. AUTO/SELF 및 대기 상태는 데이터로 표현 |
| tbl_source, tbl_source_processing_attempt, tbl_source_cleanup | SHA-256 중복 자료, 현재 유효 시도 결과 반영 여부, 파일·그래프 버전별 삭제 작업. 외부 파일 객체 저장소 및 Neo4j 삭제는 서버 처리 |
| tbl_question, tbl_slot_question, tbl_slot_option | 유형별 정답 컬럼 검증, 항상 원래 보기 순서 보존, 복합 FK로 해당 출제 보기만 선택 |
| tbl_member, tbl_hint_usage, tbl_action_result | 무료 힌트는 가입 기준 주기, 같은 출제 최대 1회 차감, 만점 보너스 및 금화는 행동칸별 결과 1건 |
| tbl_emotion_assessment, tbl_action_slot | 시작 감정과 스탯으로 재화 감액. 지속 칸 수는 start_emotion_id 및 완료 슬롯 이력을 통해 집계 |
| tbl_festival, tbl_festival_entrant, tbl_festival_match 등 | 같은 해 1건, 상대 후보 7명, 딸 1명, 8강→4강→결승. 참가·선택·문항·근거·선택 요소·결과 분리 |
| tbl_daughter_ending, tbl_ending_catalog | 회차당 엔딩 1건, 지급과 잠금 후보 및 판정 당시 구독 상태 보존. 엔딩 조건은 최종 스탯과 실제 아르바이트·수확제·가출 기록을 집계 |
| tbl_item, tbl_inventory, tbl_purchase, tbl_item_use | 아이템 유형, 양수 수량, 결제 기록, 가구 배치 등 소유자와 분류 검증 |
| tbl_ranking_group, tbl_ranking_entry | 해당 월·회원 한 그룹, 해당 월 첫날, NULL과 0 구분. 공동 순위는 RANK() |
| tbl_member.idempotency_records | API 유형·대상·정규화된 요청 및 최초 성공 응답을 같은 트랜잭션에 보존. 고유 요청 키와 각 업무 결과 행을 활용 |

## 3. 서버 구현 단계에서 필요한 처리

PK/FK/UNIQUE/CHECK와 주요 교차 관계 검사는 SQL에 포함했습니다. 다음은 DB 트랜잭션을 이용하는 Spring Boot/FastAPI의 업무 로직입니다.

- 회원·딸·학습 자료 접근 권한 및 구독 상태 판정, JWT, 소셜 토큰 서명과 해시 비교
- 최초 요청 키 및 진행 중 요청 충돌 제어, 회원별 행 잠금, 성공 응답의 멱등 저장
- 인증 실패 잠금, 비밀번호 재설정 토큰 만료, 탈퇴 유예 배치와 파일 정리
- 월별 3개 슬롯 편성, 플래시카드/퀴즈 출제 최소 수량, 최초 보상, 힌트 재열람, 타이머 종료, 잘못된 이전 소주제 집계 방지
- 퀴즈 채점·스트레스·성장·금화 정산 및 같은 칸 중복 정산 방지
- 수확제 8인 대진과 경기별 전체 콘텐츠 생성·검증·저장, 기권·불참 처리, 보상 정산
- 6년 엔딩 후보 우선순위, 유료 엔딩 잠금, 이후 판정 결과 유지
- 금화·인벤토리·사용 이력·가구 배치·보따리 확률 확인을 한 트랜잭션에서 정산
- 보관 카드 최대 50장 및 FIFO 제거, 랭킹 30명 단위 그룹 편성, 동시 요청의 경쟁 상태 제어
- Neo4j의 실제 개념 그래프와 pgvector 1536차원 임베딩 생성 및 연동

FK와 CHECK가 있어도 서비스의 규칙 처리까지 자동으로 구현되는 것은 아닙니다. 외부 AI·파일·결제·인증 연동은 실제 백엔드 테스트가 필요합니다.

## 4. 확정값과 테스트용 기준안

| 항목 | 더미데이터에서의 적용 |
|---|---|
| 수확제 | S/A/B/C 600/450/300/150G 및 3/2/1/0 스탯, 상대 이름 7개는 테스트용 이름 |
| 상점 | 1,000G 보따리와 2,000G 진도 초기화권, 다른 가격·간식 효과는 기획서 범위 안의 테스트 기준값 |
| 보따리 | GOLD 구매 fixture만 삽입. 현금 컬럼은 ERD에 정의되어 있으므로 유지 |
| 엔딩 | 최신 기획서 컷라인으로 10종 판정 직전 데이터와 무료 상위 잠금 추가 케이스 |
| 랭킹 | 950·950·800·0·NULL을 예시 점수로 사용. 실제 점수 공식 및 승강급 기준은 구현 중 결정 |
| 4×4 스피드 빙고 | 고도화 검토안. 3×3·9문제 확정 MVP를 fixture에 반영. 4×4의 정확한 문제 수 및 제한시간이 확정되면 ERD 49번 최대 문항 수와 함께 조정 |
| 학습 원본 / 외형 | 실제 TXT fixture 파일과 SHA-256·크기는 일치합니다. 외형 경로는 자산 연결 테스트용 자리표시자입니다. 20MB·100쪽 PDF는 구독 한도 검증에만 사용하는 메타데이터 |
| RAG | 모든 텍스트 청크의 embedding은 NULL. 실제 임베딩 모델로 계산한 1536차원 벡터를 저장한 뒤 검색 품질을 테스트 |

## 5. API 105개별 대응표

명세에 기재된 관련 기능 ID와 ERD의 기능별 대응표, 상세 페이지의 물리 테이블 참조를 합쳐 주요 저장·조회 대상을 정리했습니다. 화면·입력 검증 및 내부 계산은 서버 로직을 함께 사용할 수 있습니다.

| API ID / 상세 문서 | 기능 | 관련 기능 | 범위 | 주요 관련 테이블 |
|---|---|---|---|---|
| [ACT-API-001](https://app.notion.com/p/4ef1e900e05c839fac7881fb7b1aaf8e) | 플래시카드 완료(통과·보관) 제출 | ACT-001, DOC-012 | MVP | `tbl_slot_flashcard`, `tbl_saved_flashcard`, `tbl_action_result`, `tbl_chapter_unlock`, `tbl_flashcard` |
| [ACT-API-002](https://app.notion.com/p/eda1e900e05c830b9fa081112f6fb193) | 채점형 퀴즈 시작 | ACT-002, ACT-011 | MVP | `tbl_action_slot`, `tbl_slot_question`, `tbl_slot_option`, `tbl_hint_usage` |
| [ACT-API-003](https://app.notion.com/p/0021e900e05c83b6849701361771a30e) | 타이머 O/X 답안 처리 | ACT-003, ACT-012 | 공동 | `tbl_slot_question`, `tbl_member`, `tbl_inventory`, `tbl_item_use`, `tbl_action_slot` |
| [ACT-API-004](https://app.notion.com/p/5ea1e900e05c835a9ac00146dbb6a8ca) | 4지선다 답안 처리 | ACT-004, ACT-012 | 공동 | `tbl_question_option`, `tbl_slot_option`, `tbl_slot_question`, `tbl_member`, `tbl_inventory`, `tbl_item_use`, `tbl_action_slot` |
| [ACT-API-005](https://app.notion.com/p/5e91e900e05c83a1a37a01f1bbd9c326) | 주관식 답안 처리 | ACT-005, ACT-012 | 공동 | `tbl_question`, `tbl_slot_question`, `tbl_action_result`, `tbl_member`, `tbl_inventory`, `tbl_item_use`, `tbl_action_slot` |
| [ACT-API-006](https://app.notion.com/p/9b41e900e05c834d9a83012c75c6e6c7) | 만점 보너스 지급 | ACT-006 | MVP | `tbl_action_result`, `tbl_hint_usage` |
| [ACT-API-007](https://app.notion.com/p/ceb1e900e05c833a87e701287943fea9) | 퀴즈 종료 및 기본 성장 반영 | ACT-007, ACT-011 | MVP | `tbl_slot_question`, `tbl_action_result`, `tbl_daughter`, `tbl_action_slot`, `tbl_slot_option`, `tbl_hint_usage` |
| [ACT-API-008](https://app.notion.com/p/cda1e900e05c83a589820155c3f617fc) | 아르바이트 재화 반영 | ACT-008 | MVP | `tbl_action_slot`, `tbl_action_result`, `tbl_member` |
| [ACT-API-009](https://app.notion.com/p/9751e900e05c833ea3b2010db945ac99) | 휴식 처리 | ACT-009 | MVP | `tbl_action_slot`, `tbl_rest_chat`, `tbl_chat`, `tbl_action_result` |
| [ACT-API-010](https://app.notion.com/p/a671e900e05c8367ad0e81ad7b26aeba) | 간식 주기 | ACT-010 | 고도화 | `tbl_inventory`, `tbl_snack_effect`, `tbl_item_use`, `tbl_daughter` |
| [ACT-API-011](https://app.notion.com/p/87d1e900e05c82ef843201358fcfd4fb) | 진행 중 행동칸 조회(이어 풀기) | ACT-011 | MVP | `tbl_action_slot`, `tbl_slot_question`, `tbl_slot_option`, `tbl_hint_usage`, `tbl_action_result` |
| [ACT-API-012](https://app.notion.com/p/a251e900e05c820c80f2018db2801607) | 스트레스 방어권 켜기·끄기 | ACT-012 | 고도화 | `tbl_member`, `tbl_inventory`, `tbl_item_use`, `tbl_slot_question` |
| [ACT-API-013](https://app.notion.com/p/6a91e900e05c83e197a781b64e248dab) | 인벤토리 조회 | ACT-010, SHP-004, SHP-006 | 고도화 | `tbl_inventory`, `tbl_snack_effect`, `tbl_item_use`, `tbl_daughter`, `tbl_room_placement`, `tbl_member`, `tbl_subject_progress`, `tbl_chapter_unlock`, `tbl_item` |
| [ACT-API-014](https://app.notion.com/p/e341e900e05c8351b00581be867555ca) | 플래시카드 세트 조회 | ACT-001 | MVP | `tbl_slot_flashcard`, `tbl_saved_flashcard`, `tbl_action_result`, `tbl_chapter_unlock` |
| [AI-API-001](https://app.notion.com/p/04f1e900e05c8340b5c3817b99a524b7) | 학습 자료 원문 분할 및 임베딩 | DOC-002 | MVP | `tbl_source_locator`, `tbl_source_chunk`, `tbl_source_processing_attempt`, `tbl_source`, `tbl_member_material` |
| [AI-API-002](https://app.notion.com/p/d0c1e900e05c837692700165c264a190) | 핵심 개념 및 관계 추출 | DOC-002 | MVP | `tbl_source_locator`, `tbl_source_chunk`, `tbl_source_processing_attempt`, `tbl_source`, `tbl_member_material` |
| [AI-API-003](https://app.notion.com/p/97c1e900e05c8395b9c101dc1fd6f6f6) | 소주제 학습 콘텐츠 생성 | DOC-004 | MVP | `tbl_note_block`, `tbl_question`, `tbl_question_option`, `tbl_question_evidence`, `tbl_source` |
| [AI-API-004](https://app.notion.com/p/5f41e900e05c83a8bde7013428a4c814) | 수확제 콘텐츠 생성 | FES-007 | MVP | `tbl_festival`, `tbl_festival_question`, `tbl_festival_part`, `tbl_festival_part_evidence` |
| [AI-API-005](https://app.notion.com/p/0471e900e05c83a29043810f71d8ee6f) | 챗봇 답변·근거 생성 | REL-003 | MVP | `tbl_chat`, `tbl_chat_evidence`, `tbl_emotion_assessment`, `tbl_source` |
| [AI-API-006](https://app.notion.com/p/b451e900e05c82d88b72816eb4958642) | 자료 처리 완료 콜백 | DOC-002 | MVP | `tbl_source_locator`, `tbl_source_chunk`, `tbl_source_processing_attempt` |
| [AI-API-007](https://app.notion.com/p/36b1e900e05c82c8b056810dcded8bbb) | 주관식 AI 채점 | ACT-005 | MVP | `tbl_question`, `tbl_slot_question`, `tbl_action_result` |
| [AI-API-008](https://app.notion.com/p/e8a1e900e05c839982d881dbd4c8feb5) | 주관식 추가 문항 생성 | DOC-004 | MVP | `tbl_note_block`, `tbl_question`, `tbl_question_option`, `tbl_question_evidence`, `tbl_source`, `tbl_source_processing_attempt` |
| [AUTH-API-001](https://app.notion.com/p/03c1e900e05c8310b3640165779021e0) | 회원가입 | AUTH-002 | MVP | `tbl_member`, `tbl_member_auth` |
| [AUTH-API-002](https://app.notion.com/p/53b1e900e05c829887bb0120acde247e) | 추천 닉네임 조회 | AUTH-002 | MVP | `tbl_member`, `tbl_member_auth` |
| [AUTH-API-003](https://app.notion.com/p/82c1e900e05c83b6831201fe53e8a243) | 이메일 로그인 | AUTH-001, AUTH-007 | MVP | `tbl_member`, `tbl_member_auth`, `tbl_session`, `tbl_member_material`, `tbl_subscription_period`, `tbl_withdrawal` |
| [AUTH-API-004](https://app.notion.com/p/3121e900e05c83b6bcda010ec2f897c6) | 소셜 로그인 | AUTH-001, AUTH-007 | MVP | `tbl_member`, `tbl_member_auth`, `tbl_session`, `tbl_member_material`, `tbl_subscription_period`, `tbl_withdrawal` |
| [AUTH-API-005](https://app.notion.com/p/ac61e900e05c832bb8ea017846caf83c) | 로그아웃 | AUTH-004 | MVP | `tbl_session` |
| [AUTH-API-006](https://app.notion.com/p/79a1e900e05c8365ab7e010ce0889c80) | 내 진입 상태 조회 | AUTH-003, CHR-005 | MVP | `tbl_member`, `tbl_daughter`, `tbl_daughter_ending`, `tbl_subscription_period` |
| [AUTH-API-007](https://app.notion.com/p/1101e900e05c82bc9e8b8142665f59ed) | 인증·인가 공통 처리 | AUTH-007 | MVP | `tbl_member`, `tbl_session`, `tbl_member_material`, `tbl_subscription_period` |
| [AUTH-API-008](https://app.notion.com/p/2fc1e900e05c8202ab1001916f22c475) | 입력값 검증 및 표준 오류 응답 | AUTH-008 | MVP | 입력/화면 또는 서버 처리 |
| [AUTH-API-009](https://app.notion.com/p/10e1e900e05c829cb65001123d431fcb) | 회원 정보 조회 | AUTH-005 | 고도화 | `tbl_member`, `tbl_subscription_period`, `tbl_withdrawal` |
| [AUTH-API-010](https://app.notion.com/p/42a1e900e05c8258a94e819bd56c8e8e) | 회원 탈퇴 | AUTH-005 | 고도화 | `tbl_member`, `tbl_subscription_period`, `tbl_withdrawal` |
| [AUTH-API-011](https://app.notion.com/p/6781e900e05c8229b7f8010289b06b9e) | 비밀번호 재설정 요청 | AUTH-006 | 고도화 | `tbl_password_reset`, `tbl_member_auth`, `tbl_session` |
| [AUTH-API-012](https://app.notion.com/p/9231e900e05c83efa7ac01e043ab8358) | 비밀번호 재설정 | AUTH-006 | 고도화 | `tbl_password_reset`, `tbl_member_auth`, `tbl_session` |
| [AUTH-API-013](https://app.notion.com/p/d4f1e900e05c82a5ac140159f36f2e4f) | 닉네임 변경권 사용 | AUTH-009, SHP-006 | 고도화 | `tbl_member`, `tbl_inventory`, `tbl_item_use`, `tbl_subject_progress`, `tbl_chapter_unlock` |
| [AUTH-API-014](https://app.notion.com/p/d261e900e05c833fbe0581495ad2963e) | 소셜 가입 완료 | AUTH-001, AUTH-002, AUTH-007 | MVP | `tbl_member`, `tbl_member_auth`, `tbl_session`, `tbl_member_material`, `tbl_subscription_period` |
| [AUTH-API-015](https://app.notion.com/p/08f1e900e05c83b4a74d8106a7131e3f) | 회원 탈퇴 철회 | AUTH-005 | 고도화 | `tbl_member`, `tbl_subscription_period`, `tbl_withdrawal` |
| [CHR-API-001](https://app.notion.com/p/b041e900e05c838b8b7f0176e51f996f) | 딸 초기화 | CHR-004 | MVP | `tbl_daughter_reset`, `tbl_daughter`, `tbl_archived_note`, `tbl_saved_flashcard` |
| [CHR-API-002](https://app.notion.com/p/fb91e900e05c824cb78f014f1e6281e6) | 딸 생성 | CHR-001, CHR-005 | MVP | `tbl_member`, `tbl_daughter`, `tbl_subscription_period` |
| [CHR-API-003](https://app.notion.com/p/ba41e900e05c82cd80698163077e73a3) | 육성 메인 조회 | CHR-002, CHR-003 | MVP | `tbl_month_plan`, `tbl_appearance_image`, `tbl_daughter`, `tbl_subject_progress` |
| [DBG-API-001](https://app.notion.com/p/1aa1e900e05c8360983f81fe7e909ac7) | 연차·월 이동 | DBG-001 | MVP | `tbl_debug_adjustment`, `tbl_daughter`, `tbl_festival` |
| [DBG-API-002](https://app.notion.com/p/c5a1e900e05c83eabc6d81db8a78a68b) | 수치 주입 | DBG-001 | MVP | `tbl_debug_adjustment`, `tbl_daughter`, `tbl_festival` |
| [DBG-API-003](https://app.notion.com/p/4991e900e05c8268a060819fca5e1968) | 가출·엔딩 판정 실행 | DBG-001 | MVP | `tbl_debug_adjustment`, `tbl_daughter`, `tbl_festival` |
| [DBG-API-004](https://app.notion.com/p/64a1e900e05c83a6bab48190ee687a0f) | 수확제 부문 실행 | DBG-001 | MVP | `tbl_debug_adjustment`, `tbl_daughter`, `tbl_festival` |
| [DOC-API-001](https://app.notion.com/p/3451e900e05c82c4b513812483692e0b) | 과목 목록 조회 | DOC-008 | MVP | `tbl_source`, `tbl_member_material`, `tbl_archived_note`, `tbl_saved_flashcard` |
| [DOC-API-002](https://app.notion.com/p/1f21e900e05c8391b11801952e0ee91a) | 과목 삭제 | DOC-008 | MVP | `tbl_source`, `tbl_member_material`, `tbl_archived_note`, `tbl_saved_flashcard` |
| [DOC-API-003](https://app.notion.com/p/d721e900e05c83d8a62701fa28b2d55e) | 자료 처리 재시도 | DOC-009, DOC-002 | MVP | `tbl_source_processing_attempt`, `tbl_festival`, `tbl_chat`, `tbl_source_locator`, `tbl_source_chunk` |
| [DOC-API-004](https://app.notion.com/p/0af1e900e05c83988c3d01f3fab09c2c) | AI 생성 실패 폴백 | DOC-009 | MVP | `tbl_source_processing_attempt`, `tbl_festival`, `tbl_chat` |
| [DOC-API-005](https://app.notion.com/p/1661e900e05c8344b53901db0f79ef2d) | 보관 플래시카드 조회 | DOC-012 | MVP | `tbl_saved_flashcard`, `tbl_flashcard` |
| [DOC-API-006](https://app.notion.com/p/7551e900e05c829cae4281954b2d98ad) | 보관 플래시카드 삭제 | DOC-012 | MVP | `tbl_saved_flashcard`, `tbl_flashcard` |
| [DOC-API-007](https://app.notion.com/p/b401e900e05c82ccb40f0191ae4ba0df) | 보관된 정리 노트 목록 조회 | DOC-013 | MVP | `tbl_archived_note`, `tbl_archived_note_chapter`, `tbl_note_block` |
| [DOC-API-008](https://app.notion.com/p/3451e900e05c8288a91b017af87b9ea0) | 보관된 정리 노트 열람 | DOC-013 | MVP | `tbl_archived_note`, `tbl_archived_note_chapter`, `tbl_note_block` |
| [DOC-API-009](https://app.notion.com/p/0d41e900e05c8310acbd01ff0d3c938e) | 보관된 정리 노트 삭제 | DOC-013, DOC-008 | MVP | `tbl_archived_note`, `tbl_archived_note_chapter`, `tbl_note_block`, `tbl_source`, `tbl_member_material`, `tbl_saved_flashcard` |
| [DOC-API-010](https://app.notion.com/p/58b1e900e05c83cfb2ad01e8169364ba) | 고정 주제 프리셋 목록 조회 | DOC-010 | 고도화 | `tbl_source_preset`, `tbl_member_material_preset` |
| [DOC-API-011](https://app.notion.com/p/6951e900e05c8334bec20125f0224de9) | 고정 주제 프리셋 선택 | DOC-010 | 고도화 | `tbl_source_preset`, `tbl_member_material_preset` |
| [DOC-API-012](https://app.notion.com/p/0191e900e05c824db9e30180a9a580a0) | 학습 자료 업로드(과목 추가) | DOC-001 | MVP | `tbl_source`, `tbl_member_material`, `tbl_source_processing_attempt` |
| [DOC-API-013](https://app.notion.com/p/e221e900e05c83aab6c5017b5e845777) | 커리큘럼 구성 및 반영 | DOC-003 | MVP | `tbl_subtopic`, `tbl_subtopic_concept`, `tbl_subject_progress` |
| [DOC-API-014](https://app.notion.com/p/d421e900e05c83faa19801142631eae8) | 소주제 첫 진입 시 노트 장 추가 | DOC-005, SCH-002 | MVP | `tbl_subtopic`, `tbl_chapter_unlock`, `tbl_month_plan`, `tbl_member`, `tbl_source_processing_attempt`, `tbl_festival` |
| [DOC-API-015](https://app.notion.com/p/6081e900e05c835ca25b81a01a30f7f7) | 딸의 정리 노트 열람 | DOC-006, DOC-011 | MVP | `tbl_note_block`, `tbl_note_block_evidence`, `tbl_chapter_unlock`, `tbl_archived_note`, `tbl_subtopic_concept` |
| [DOC-API-016](https://app.notion.com/p/c091e900e05c822abf82016aea554c60) | 퀴즈 힌트 사용 | DOC-007, ACT-006 | MVP | `tbl_member`, `tbl_hint_usage`, `tbl_question`, `tbl_note_block`, `tbl_item_use`, `tbl_action_result` |
| [DOC-API-017](https://app.notion.com/p/c4b1e900e05c830ab151013cfc489cc9) | 자료 처리 상태 및 커리큘럼 조회 | DOC-001, DOC-003 | MVP | `tbl_source`, `tbl_member_material`, `tbl_source_processing_attempt`, `tbl_subtopic`, `tbl_subtopic_concept`, `tbl_subject_progress` |
| [END-API-001](https://app.notion.com/p/07a1e900e05c83738697018cac8e5b95) | 엔딩 판정 및 잠금 표시 | END-001, END-002 | 공동 | `tbl_daughter_ending`, `tbl_ending_catalog`, `tbl_action_result`, `tbl_festival_result` |
| [END-API-002](https://app.notion.com/p/1741e900e05c826caeeb8179f70be9d4) | 엔딩 결과 조회 | END-001, END-002 | 공동 | `tbl_daughter_ending`, `tbl_ending_catalog`, `tbl_action_result`, `tbl_festival_result` |
| [END-API-003](https://app.notion.com/p/25b1e900e05c82d397bb814ba767131e) | 엔딩 후 과목 자료 처리 | END-003 | 고도화 | `tbl_archived_note`, `tbl_archived_note_chapter`, `tbl_member_material`, `tbl_subject_progress` |
| [FES-API-001](https://app.notion.com/p/6761e900e05c82aca606812f98ec61a8) | 연간 수확제 종목 선택 | FES-001 | MVP | `tbl_festival`, `tbl_month_plan`, `tbl_festival_play` |
| [FES-API-002](https://app.notion.com/p/bd71e900e05c8250a40701dc28aea184) | 스피드 빙고 선택 결과 제출 | FES-002 | MVP | `tbl_festival_question`, `tbl_festival_part`, `tbl_festival_solution`, `tbl_festival_play` |
| [FES-API-003](https://app.notion.com/p/9741e900e05c826b92938114ff3fade1) | 핀포인트 답 제출 | FES-003 | MVP | `tbl_festival_question`, `tbl_festival_solution`, `tbl_festival_play_choice` |
| [FES-API-004](https://app.notion.com/p/cdc1e900e05c838587d001837474705a) | 스피드벨 타격 제출 | FES-004 | MVP | `tbl_festival_match_side`, `tbl_festival_question`, `tbl_festival_play` |
| [FES-API-005](https://app.notion.com/p/5551e900e05c83f4973b0158a443d80f) | 워드 퍼즐 결과 제출 | FES-005 | MVP | `tbl_festival_question`, `tbl_festival_solution`, `tbl_festival_play_choice` |
| [FES-API-006](https://app.notion.com/p/f991e900e05c82b09fbc819a49aeb956) | 수확제 등급 및 보상 반영 | FES-006 | MVP | `tbl_festival_rank_rule`, `tbl_festival_result`, `tbl_member` |
| [FES-API-007](https://app.notion.com/p/9cb1e900e05c82adab87013ae762e07c) | 수확제 건너뛰기 | FES-001 | MVP | `tbl_festival`, `tbl_month_plan`, `tbl_festival_play` |
| [FES-API-008](https://app.notion.com/p/b371e900e05c83ca89d981e272820b3a) | 토너먼트 대진 조회 | FES-008 | MVP | `tbl_festival_entrant`, `tbl_festival_match`, `tbl_festival_match_side` |
| [FES-API-009](https://app.notion.com/p/a171e900e05c829e8c398145c7b13064) | 대진 및 상대 생성 | FES-008 | MVP | `tbl_festival_entrant`, `tbl_festival_match`, `tbl_festival_match_side` |
| [FES-API-010](https://app.notion.com/p/b911e900e05c83e692d3817a2060af43) | 수확제 문제 다시 만들기 | FES-007 | MVP | `tbl_festival`, `tbl_festival_question`, `tbl_festival_part`, `tbl_festival_part_evidence` |
| [FES-API-011](https://app.notion.com/p/c991e900e05c8385ac89816146b8ca99) | 수확제 경기 기권 | FES-001, FES-006 | MVP | `tbl_festival`, `tbl_month_plan`, `tbl_festival_play`, `tbl_festival_rank_rule`, `tbl_festival_result`, `tbl_member` |
| [FES-API-012](https://app.notion.com/p/7cd1e900e05c8261ba4501644cef7544) | 수확제 종목 조회 | FES-001 | MVP | `tbl_festival`, `tbl_month_plan`, `tbl_festival_play` |
| [FES-API-013](https://app.notion.com/p/9ae1e900e05c8290b72601869fc79d46) | 스피드 빙고 콘텐츠 조회 | FES-002 | MVP | `tbl_festival_question`, `tbl_festival_part`, `tbl_festival_solution`, `tbl_festival_play` |
| [FES-API-014](https://app.notion.com/p/9c61e900e05c8295a4b5814fc2df2eac) | 핀포인트 문제 조회 | FES-003 | MVP | `tbl_festival_question`, `tbl_festival_solution`, `tbl_festival_play_choice` |
| [FES-API-015](https://app.notion.com/p/9e81e900e05c8342a37e81c30de37882) | 스피드벨 카드 조회 | FES-004 | MVP | `tbl_festival_match_side`, `tbl_festival_question`, `tbl_festival_play` |
| [FES-API-016](https://app.notion.com/p/2e61e900e05c829b82190189bfec3dfc) | 워드 퍼즐 문제 조회 | FES-005 | MVP | `tbl_festival_question`, `tbl_festival_solution`, `tbl_festival_play_choice` |
| [REL-API-001](https://app.notion.com/p/44b1e900e05c835b9a1d81db8245c793) | 감정 상태 판정 | REL-002, REL-003 | MVP | `tbl_emotion_assessment`, `tbl_daughter`, `tbl_chat`, `tbl_chat_evidence` |
| [REL-API-002](https://app.notion.com/p/ac11e900e05c831e8133015bc7702a25) | 딸 챗봇 질문 | REL-003, ACT-009 | MVP | `tbl_chat`, `tbl_chat_evidence`, `tbl_emotion_assessment`, `tbl_action_slot`, `tbl_rest_chat`, `tbl_action_result`, `tbl_member_material` |
| [REL-API-003](https://app.notion.com/p/60e1e900e05c83e189ca8132cd7b2e4c) | 미접속 호감도 반영 | REL-004 | 고도화 | `tbl_member`, `tbl_daughter`, `tbl_session` |
| [REL-API-004](https://app.notion.com/p/2d01e900e05c825184350141f36cfec6) | 가출 판정 | REL-005 | MVP | `tbl_runaway`, `tbl_daughter` |
| [REL-API-005](https://app.notion.com/p/10d1e900e05c8293a5d10180b83b2497) | 복귀 처리 | REL-006 | MVP | `tbl_runaway`, `tbl_daughter`, `tbl_emotion_assessment` |
| [REL-API-006](https://app.notion.com/p/9161e900e05c82928a4a8117647faa50) | 가출 중 다음 달 진행 | REL-005, REL-006, SCH-002, SCH-003 | MVP | `tbl_runaway`, `tbl_daughter`, `tbl_month_plan`, `tbl_member`, `tbl_source_processing_attempt`, `tbl_festival`, `tbl_daughter_ending`, `tbl_action_result` |
| [RNK-API-001](https://app.notion.com/p/c421e900e05c82378c61012bf2461f19) | 그룹 랭킹 조회 | RNK-002 | 고도화 | `tbl_ranking_group`, `tbl_ranking_entry`, `tbl_member` |
| [RNK-API-002](https://app.notion.com/p/5701e900e05c82fe9f260134ca989aa6) | 티어·그룹 편성 및 월간 초기화 | RNK-001, RNK-002 | 고도화 | `tbl_ranking_group`, `tbl_ranking_entry`, `tbl_member` |
| [SCH-API-001](https://app.notion.com/p/43e1e900e05c83459a7281631cc4e62c) | 월간 활동 편성 | SCH-001 | MVP | `tbl_month_plan`, `tbl_action_slot`, `tbl_subject_progress`, `tbl_daughter`, `tbl_member_material` |
| [SCH-API-002](https://app.notion.com/p/6dc1e900e05c8262b41c81f4a2226e8a) | 월간 진행 전환 | SCH-002 | MVP | `tbl_month_plan`, `tbl_member`, `tbl_source_processing_attempt`, `tbl_festival`, `tbl_action_result` |
| [SCH-API-003](https://app.notion.com/p/6151e900e05c82c8b8510148a648b884) | 연차 진행 전환 | SCH-003 | MVP | `tbl_month_plan`, `tbl_daughter`, `tbl_festival`, `tbl_daughter_ending` |
| [SCH-API-004](https://app.notion.com/p/ecf1e900e05c82fda493012d90c6c117) | 다음 소주제로 넘기기 | SCH-004 | MVP | `tbl_subject_progress`, `tbl_action_slot`, `tbl_chapter_unlock`, `tbl_member` |
| [SCH-API-005](https://app.notion.com/p/1471e900e05c83daa3d60143eb6efb75) | 소주제 넘김 설정 | SCH-004, SCH-002 | MVP | `tbl_subject_progress`, `tbl_action_slot`, `tbl_chapter_unlock`, `tbl_member`, `tbl_month_plan`, `tbl_source_processing_attempt`, `tbl_festival` |
| [SHP-API-001](https://app.notion.com/p/3bb1e900e05c83e9b535817464198a0f) | 상점 목록 조회 | SHP-001, SHP-002 | 고도화 | `tbl_shop_offer`, `tbl_item` |
| [SHP-API-002](https://app.notion.com/p/5e61e900e05c83f8aae881968298cd15) | 인게임 상품 구매 | SHP-003 | 고도화 | `tbl_purchase`, `tbl_inventory`, `tbl_member`, `tbl_shop_offer` |
| [SHP-API-003](https://app.notion.com/p/79e1e900e05c824cae8b01a912c18661) | 보따리 확률 조회 | SHP-007 | 고도화 | `tbl_bundle_pool_item`, `tbl_bundle_draw`, `tbl_purchase`, `tbl_inventory` |
| [SHP-API-004](https://app.notion.com/p/3ea1e900e05c82798b010189f871fd7f) | 보따리 구매·개봉 | SHP-007 | 고도화 | `tbl_bundle_pool_item`, `tbl_bundle_draw`, `tbl_purchase`, `tbl_inventory`, `tbl_member` |
| [SHP-API-005](https://app.notion.com/p/b4f1e900e05c8373822c814c051bb3eb) | 아이템 사용 | SHP-006 | 고도화 | `tbl_item_use`, `tbl_inventory`, `tbl_member`, `tbl_subject_progress`, `tbl_chapter_unlock` |
| [SHP-API-006](https://app.notion.com/p/afa1e900e05c838381d6010dacc0e798) | 방 조회 | SHP-004 | 고도화 | `tbl_room_placement`, `tbl_inventory` |
| [SHP-API-007](https://app.notion.com/p/fbb1e900e05c838ebaf38131c6968857) | 가구 배치 | SHP-004 | 고도화 | `tbl_room_placement`, `tbl_inventory` |
| [SHP-API-008](https://app.notion.com/p/6581e900e05c82bba91f81ad4e2a0be7) | 옷장 조회 | SHP-005 | 고도화 | `tbl_daughter_worn_item`, `tbl_appearance_image`, `tbl_inventory` |
| [SHP-API-009](https://app.notion.com/p/93a1e900e05c82029e55813c61e078ee) | 외형 적용 | SHP-005 | 고도화 | `tbl_daughter_worn_item`, `tbl_appearance_image`, `tbl_inventory` |
| [SUB-API-001](https://app.notion.com/p/3801e900e05c830f83ba01a808a4276f) | 월간 구독 혜택 적용 | SUB-001 | 고도화 | `tbl_subscription_period`, `tbl_member_material`, `tbl_daughter_ending` |
| [SUB-API-002](https://app.notion.com/p/a351e900e05c82fcbc8b018ccd0f42d9) | 구독 만료 시 유지 과목 선택 | SUB-002 | 고도화 | `tbl_subscription_period`, `tbl_member_material` |
| [SUB-API-003](https://app.notion.com/p/afb1e900e05c82c793ce81b99d84db47) | 구독 신청(모의 결제) | SUB-001 | 고도화 | `tbl_subscription_period`, `tbl_member_material`, `tbl_daughter_ending` |

## 6. 물리 테이블 목록

| 번호 | 논리명 | 이름 | 컬럼 수 |
|---:|---|---|---:|
| 1 | 회원 | `tbl_member` | 14 |
| 2 | 회원 인증 정보 | `tbl_member_auth` | 6 |
| 3 | 로그인 세션 | `tbl_session` | 7 |
| 4 | 비밀번호 재설정 요청 | `tbl_password_reset` | 6 |
| 5 | 계정 탈퇴 요청 | `tbl_withdrawal` | 5 |
| 6 | 유료 구독 기간 | `tbl_subscription_period` | 4 |
| 7 | 딸 육성 회차 | `tbl_daughter` | 15 |
| 8 | 초기화 사용 이력 | `tbl_daughter_reset` | 5 |
| 9 | 적용 감정 판정 | `tbl_emotion_assessment` | 6 |
| 10 | 가출 회차 | `tbl_runaway` | 7 |
| 11 | 엔딩 정의 | `tbl_ending_catalog` | 6 |
| 12 | 엔딩 판정 결과 | `tbl_daughter_ending` | 5 |
| 13 | 공통 학습 자료 식별 | `tbl_source` | 6 |
| 14 | 원본 정리 작업 | `tbl_source_cleanup` | 8 |
| 15 | 고정 주제 프리셋 | `tbl_source_preset` | 3 |
| 16 | 회원 과목 | `tbl_member_material` | 7 |
| 17 | 회원 과목 프리셋 연결 | `tbl_member_material_preset` | 2 |
| 18 | 자료 처리 단계 시도 | `tbl_source_processing_attempt` | 12 |
| 19 | 원문 근거 위치 | `tbl_source_locator` | 7 |
| 20 | 검색용 텍스트 청크 | `tbl_source_chunk` | 4 |
| 21 | 공통 소주제 | `tbl_subtopic` | 5 |
| 22 | 소주제와 개념 연결 | `tbl_subtopic_concept` | 2 |
| 23 | 정리 노트 칸 | `tbl_note_block` | 5 |
| 24 | 노트 칸 근거 연결 | `tbl_note_block_evidence` | 3 |
| 25 | 보관된 정리 노트 | `tbl_archived_note` | 4 |
| 26 | 보관 노트의 장 | `tbl_archived_note_chapter` | 2 |
| 27 | 회원별 과목 진도 | `tbl_subject_progress` | 4 |
| 28 | 노트 장 공개 기록 | `tbl_chapter_unlock` | 4 |
| 29 | 월간 일정 | `tbl_month_plan` | 5 |
| 30 | 월간 행동칸 | `tbl_action_slot` | 9 |
| 31 | 행동칸 성장 결과 | `tbl_action_result` | 10 |
| 32 | 학습 문제은행 문항 | `tbl_question` | 12 |
| 33 | 문항의 기본 보기 | `tbl_question_option` | 5 |
| 34 | 문항 원문 근거 | `tbl_question_evidence` | 2 |
| 35 | 행동칸 실제 출제 | `tbl_slot_question` | 15 |
| 36 | 출제된 4지선다 보기 순서 | `tbl_slot_option` | 5 |
| 37 | 힌트 사용 이력 | `tbl_hint_usage` | 4 |
| 38 | 공통 플래시카드 | `tbl_flashcard` | 5 |
| 39 | 행동칸 카드 제시·선택 | `tbl_slot_flashcard` | 6 |
| 40 | 보관 중인 플래시카드 | `tbl_saved_flashcard` | 5 |
| 41 | 딸 챗봇 대화 | `tbl_chat` | 9 |
| 42 | 휴식 행동칸의 대화 연결 | `tbl_rest_chat` | 2 |
| 43 | 챗봇 답변 근거 | `tbl_chat_evidence` | 3 |
| 44 | 연간 수확제 | `tbl_festival` | 9 |
| 45 | 수확제 상대 후보 | `tbl_festival_opponent` | 2 |
| 46 | 수확제 참가자 | `tbl_festival_entrant` | 4 |
| 47 | 수확제 경기 | `tbl_festival_match` | 5 |
| 48 | 경기 참가자별 결과 | `tbl_festival_match_side` | 5 |
| 49 | 수확제 경기 출제 단위 | `tbl_festival_question` | 8 |
| 50 | 수확제 문항 원문 근거 | `tbl_festival_question_evidence` | 2 |
| 51 | 수확제 문항·경기 구성 요소 | `tbl_festival_part` | 6 |
| 52 | 수확제 구성 요소 원문 근거 | `tbl_festival_part_evidence` | 2 |
| 53 | 수확제 문항별 정답 요소 | `tbl_festival_solution` | 4 |
| 54 | 수확제 제출·타격 기록 | `tbl_festival_play` | 8 |
| 55 | 수확제 제출 요소 | `tbl_festival_play_choice` | 4 |
| 56 | 수확제 순위·등급 기준 | `tbl_festival_rank_rule` | 5 |
| 57 | 수확제 확정 결과 | `tbl_festival_result` | 6 |
| 58 | 아이템 정의 | `tbl_item` | 5 |
| 59 | 간식 효과 | `tbl_snack_effect` | 3 |
| 60 | 상점 판매 상품 | `tbl_shop_offer` | 7 |
| 61 | 회원 아이템 보유 | `tbl_inventory` | 4 |
| 62 | 상품 구매 이력 | `tbl_purchase` | 8 |
| 63 | 보따리 추첨 대상 품목 | `tbl_bundle_pool_item` | 2 |
| 64 | 보따리 개봉·지급 결과 | `tbl_bundle_draw` | 6 |
| 65 | 아이템 사용 이력 | `tbl_item_use` | 7 |
| 66 | 방 가구 배치 | `tbl_room_placement` | 4 |
| 67 | 성장 단계별 외형 이미지 | `tbl_appearance_image` | 3 |
| 68 | 딸의 착용 외형 | `tbl_daughter_worn_item` | 3 |
| 69 | 월간 랭킹 그룹 | `tbl_ranking_group` | 4 |
| 70 | 랭킹 그룹 소속 및 점수 | `tbl_ranking_entry` | 4 |
| 71 | 디버그 조작 이력 | `tbl_debug_adjustment` | 9 |


## 최종 반영 검토 보완 계약 (2026-12-18)

- SHP-API-004 성공 기록의 요청은 payWith=GOLD와 oddsVersion이며, HTTP 201 응답에는 purchaseId, obtained의 itemId·name·category, charged, balance를 저장한다. 재요청 API에서는 원래 취득 물품·차감액을 유지하고 현재 잔액을 응답한다. seed의 requestFingerprint와 oddsVersion은 테스트용 문자열로, 서버 구현의 정규화 및 확률 계산 방식과 함께 검증한다.
- SHP-API-008/009에서 기본 헤어와 의상의 유효한 ID를 최초 조회부터 제공하고 복귀 요청을 지원한다. 기본 헤어(BASE_HAIR)와 기본 의상(BASE_OUTFIT)은 계정 가입 또는 최초 옷장 준비 과정에서 각각 무료 보유 처리한다. 초기화 SQL도 해당 보유 행을 만든다. 옷장 조회 시 기본값을 중복 표시하지 않는다.
- DBG-API-001~004는 서버 설정 DEV_ADMIN_EMAILS의 계정 본인의 회차에만 적용한다. 개발용 관리자 계정(1900)의 딸(2900)에 월 이동 이력을 저장했으며 일반 계정에 개발자 조작 이력을 부여하지 않는다.
