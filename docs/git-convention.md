# Git 컨벤션과 API별 브랜치

노션 Ground Rule(4. 컨벤션)과 API 명세서(2026-12-17 기준)를 바탕으로 정리했습니다.
노션 내용이 바뀌면 노션이 우선입니다. 리뷰어 배정과 브랜치 운영은 팀 합의 후 확정됩니다(Ground Rule 검토안).

## 1. 커밋 규칙

커밋 첫 줄과 PR 제목은 모두 `타입: 한글 작업 내용` 형식으로 씁니다. 타입 뒤에는 변경한 기능이나 작업 내용만 적습니다. 제목에 `API`라는 단어나 기능 ID·API ID를 넣지 않습니다.

| 타입 | 설명 | 예시 |
| --- | --- | --- |
| `feat` | 새 기능 추가 | `feat: 학습 자료 업로드 추가` |
| `fix` | 오류 수정 | `fix: PDF 용량 초과 응답 수정` |
| `docs` | 문서 수정 | `docs: 브랜치와 제목 작성 규칙 정리` |
| `style` | 코드 동작을 유지하는 포맷 수정 | `style: 업로드 컨트롤러 들여쓰기 정리` |
| `refactor` | 기능 동작을 유지하는 코드 구조 개선 | `refactor: 파일 검증 로직 분리` |
| `test` | 테스트 추가 또는 수정 | `test: 지원하지 않는 파일 형식 검증 추가` |
| `build` | 빌드 설정 또는 의존성 변경 | `build: PDF 파서 의존성 추가` |
| `chore` | 기타 유지보수 작업 | `chore: PR 템플릿 추가` |
| `revert` | 이전 변경 되돌리기 | `revert: 업로드 용량 제한 변경 되돌리기` |
| `del` | 기능 또는 파일 삭제 | `del: 사용하지 않는 샘플 PDF 삭제` |

## 2. PR 규칙

### 제목
- 커밋과 같은 형식으로 작성합니다. 예시 — `feat: 학습 자료 업로드 추가`
- 제목에서 `API`라는 단어와 기능 ID·API ID를 제외하고, 관련 ID와 명세 링크는 본문의 `명세` 항목에 적습니다.

### 본문 작성 원칙
- 리뷰어가 1분 안에 파악할 수 있게 핵심만 작성
- 항목마다 한 줄, 문장 대신 명사형으로 끝냄 (예: "용량 검사 추가")
- 코드를 다시 설명하지 않음. 무엇을, 왜 바꿨는지만
- 해당 없는 항목은 `없음`으로 적고 지우지 않음
- PR 하나에 API 하나. 커지면 나눔

### 본문 템플릿

```txt
## 작업 내용
- 구현하거나 수정한 내용 (1~3줄)

## 세부 내용
- 명세: 관련 기능 ID, API ID, 노션 링크 (해당 사항이 없으면 없음)
- 검증: 확인 방법과 결과 (예: 테스트 통과, Postman 200 확인)
- 리뷰 요청: 특히 봐야 할 부분 (없으면 없음)
```

### 작성 예시

```txt
## 작업 내용
- 학습 자료 업로드 추가
- 무료 회원 10MB·50쪽 초과 시 413 응답

## 세부 내용
- 명세: [DOC-001 · GAM-003](https://app.notion.com/p/4c00e5663625825fbd6d81164865108c)
- 검증: DocumentServiceTest 통과, 11MB PDF 업로드 시 FILE_TOO_LARGE 확인
- 리뷰 요청: 파일 저장 경로 처리 방식
```

### 코드 리뷰
- PR 링크를 디스코드 일일 작업 스레드에 공유하고 리뷰어를 멘션
- API 계약이나 DB 스키마를 바꾸면 영향받는 영역 담당자에게도 리뷰 요청
- 리뷰어 배정은 노션 Ground Rule 참고

### 머지 규칙
- 검증할 수 있는 시점에 PR을 열고, 리뷰의 필수 수정 사항을 반영한 뒤 머지
- 충돌이 나면 작업자와 형상관리 담당자가 함께 확인
- 기능 브랜치 → `develop` 머지. 최종 구현 완료 시 `develop` → `main` 1회 머지
- 기능을 완료하면 WBS 작업 상태 갱신

## 3. 브랜치 규칙

- `main`: 최종 결과물. 최종 구현 완료 시 `develop`에서 한 번만 머지. 직접 커밋 금지
- `develop`: 개발 기간 동안 모든 작업을 병합하는 통합 브랜치. 최신 `develop`에서 작업 브랜치를 만들고 GitHub PR로 `develop`에 머지
- API 명세 1개당 최소 1개 브랜치. 서로 다른 API는 각각 별도 브랜치
- 머지된 브랜치는 다시 쓰지 않음. 같은 API라도 머지 후 추가 구현·오류 수정·리팩토링은 최신 `develop`에서 새 브랜치
- 형식: `타입/도메인-작업내용` (소문자, 단어는 `-`로 연결)

| 타입 | 용도 |
| --- | --- |
| `feature` | 새 기능(API) 구현 |
| `fix` | 머지 후 오류 수정 |
| `refactor` | 동작을 유지하는 코드 구조 개선 |
| `docs` | `AGENTS.md`, `README.md`, `docs/` 등 문서만 수정. 에이전트 작업 지침이나 개발 환경 설정 방법을 문서로 정리할 때도 사용 |
| `chore` | 개발 도구나 프로젝트의 실제 설정 변경 등 유지보수 작업 |

머지 후 추가 작업 예시

| 브랜치명 | 설명 |
| --- | --- |
| `fix/document-file-size` | 업로드 용량 검사 오류 수정 (GAM-003 머지 후) |
| `fix/auth-login-lock` | 로그인 잠금 시간 오류 수정 (AUTH-API-003 머지 후) |
| `refactor/activity-quiz-grading` | 퀴즈 채점 로직 분리 (ACT-API-003~005 머지 후) |
| `docs/readme` | README 수정 |
| `docs/update-agents-md` | AGENTS.md 작업 지침과 관련 문서 수정 |
| `chore/project-config` | 프로젝트 환경 설정 |

## 4. API별 브랜치명

- 범위: 명세서에 담당자가 배정된 API = MVP, 나머지 = 고도화 (팀 결정)
- 단계: 명세서의 개발 단계 (0단계 12/17 ~ 4단계 12/23)
- `내부`: URI 없이 서버 안에서 처리하는 기능. 이것도 브랜치를 따로 만듦
- 같은 URI를 쓰는 API(ACT-API-003~005)도 API ID가 다르면 브랜치를 나눔
- 고도화 브랜치는 MVP 완료 후 생성

### 인증·회원 (AUTH)

| API ID | 기능 | 메서드 · URI | 범위 · 단계 | 브랜치명 |
| --- | --- | --- | --- | --- |
| AUTH-API-001 | 회원가입 | POST /v1/auth/signup | MVP · 1단계 | `feature/auth-signup` |
| AUTH-API-002 | 추천 닉네임 조회 | GET /v1/auth/nickname-suggestions | 고도화 | `feature/auth-nickname-suggestion` |
| AUTH-API-003 | 이메일 로그인 | POST /v1/auth/login | MVP · 1단계 | `feature/auth-login` |
| AUTH-API-004 | 소셜 로그인 | POST /v1/auth/social/{provider} | 고도화 | `feature/auth-social-login` |
| AUTH-API-005 | 로그아웃 | POST /v1/auth/logout | MVP · 1단계 | `feature/auth-logout` |
| AUTH-API-006 | 내 진입 상태 조회 | GET /v1/members/me/entry | MVP · 1단계 | `feature/member-entry` |
| AUTH-API-007 | 인증·인가 공통 처리 | 내부 | MVP · 0단계 | `feature/auth-security` |
| AUTH-API-008 | 입력값 검증 및 표준 오류 응답 | 내부 | MVP · 0단계 | `feature/global-error-response` |
| AUTH-API-009 | 회원 정보 조회 | GET /v1/members/me | 고도화 | `feature/member-info` |
| AUTH-API-010 | 회원 탈퇴 | DELETE /v1/members/me | 고도화 | `feature/member-withdrawal` |
| AUTH-API-011 | 비밀번호 재설정 요청 | POST /v1/auth/password-reset-requests | 고도화 | `feature/auth-password-reset-request` |
| AUTH-API-012 | 비밀번호 재설정 | POST /v1/auth/password-resets | 고도화 | `feature/auth-password-reset` |
| AUTH-API-013 | 닉네임 변경권 사용 | PUT /v1/members/me/nickname | 고도화 | `feature/member-nickname-change` |
| AUTH-API-014 | 소셜 가입 완료 | POST /v1/auth/social/complete | 고도화 | `feature/auth-social-signup-complete` |
| AUTH-API-015 | 회원 탈퇴 철회 | DELETE /v1/members/me/withdrawal | 고도화 | `feature/member-withdrawal-cancel` |

### 딸·학습 (GAM, CHR)

| API ID | 기능 | 메서드 · URI | 범위 · 단계 | 브랜치명 |
| --- | --- | --- | --- | --- |
| GAM-001 | 딸 생성 | POST /v1/games | MVP · 1단계 | `feature/daughter-create` |
| GAM-002 | 육성 메인 조회 | GET /v1/games/{gameId} | MVP · 1단계 | `feature/daughter-main` |
| GAM-003 | 학습 자료 업로드(과목 추가) | POST /v1/documents | MVP · 1단계 | `feature/document-upload` |
| GAM-004 | 커리큘럼 구성 및 반영 | 내부 | MVP · 2단계 | `feature/learning-curriculum` |
| GAM-005 | 소주제 첫 진입 시 노트 장 추가 | POST /v1/games/{gameId}/subtopics/{subtopicId}/entries | MVP · 2단계 | `feature/learning-subtopic-entry` |
| GAM-006 | 딸의 정리 노트 열람 | GET /v1/games/{gameId}/subjects/{documentId}/note | MVP · 2단계 | `feature/learning-note` |
| GAM-007 | 퀴즈 힌트 사용 | POST /v1/games/{gameId}/quiz-attempts/{attemptId}/questions/{questionId}/hints | 고도화 | `feature/activity-quiz-hint` |
| GAM-008 | 자료 처리 상태 및 커리큘럼 조회 | GET /v1/documents/{documentId} | MVP · 1단계 | `feature/document-status` |
| CHR-API-001 | 딸 초기화 | POST /v1/games/{gameId}/resets | 고도화 | `feature/daughter-reset` |

### 학습 자료 (DOC)

| API ID | 기능 | 메서드 · URI | 범위 · 단계 | 브랜치명 |
| --- | --- | --- | --- | --- |
| DOC-API-001 | 과목 목록 조회 | GET /v1/documents | MVP · 1단계 | `feature/document-list` |
| DOC-API-002 | 과목 삭제 | DELETE /v1/documents/{documentId} | 고도화 | `feature/document-delete` |
| DOC-API-003 | 자료 처리 재시도 | POST /v1/documents/{documentId}/retries | MVP · 2단계 | `feature/document-retry` |
| DOC-API-004 | AI 생성 실패 폴백 | 내부 | MVP · 3단계 | `feature/document-ai-fallback` |
| DOC-API-005 | 보관 플래시카드 조회 | GET /v1/flashcard-box | 고도화 | `feature/document-flashcard-box` |
| DOC-API-006 | 보관 플래시카드 삭제 | DELETE /v1/flashcard-box/cards/{cardId} | 고도화 | `feature/document-flashcard-box-delete` |
| DOC-API-007 | 보관된 정리 노트 목록 조회 | GET /v1/archived-notes | 고도화 | `feature/document-archived-note-list` |
| DOC-API-008 | 보관된 정리 노트 열람 | GET /v1/archived-notes/{archivedNoteId} | 고도화 | `feature/document-archived-note-detail` |
| DOC-API-009 | 보관된 정리 노트 삭제 | DELETE /v1/archived-notes/{archivedNoteId} | 고도화 | `feature/document-archived-note-delete` |
| DOC-API-010 | 고정 주제 프리셋 목록 조회 | GET /v1/presets | 고도화 | `feature/document-preset-list` |
| DOC-API-011 | 고정 주제 프리셋 선택 | POST /v1/presets/{presetId}/selections | 고도화 | `feature/document-preset-select` |

### 활동 (ACT)

| API ID | 기능 | 메서드 · URI | 범위 · 단계 | 브랜치명 |
| --- | --- | --- | --- | --- |
| ACT-API-001 | 플래시카드 완료 제출 | POST /v1/games/{gameId}/activity-slots/{slotId}/flashcards/submissions | 고도화 | `feature/activity-flashcard-submit` |
| ACT-API-001-GET | 플래시카드 세트 조회 | GET /v1/games/{gameId}/activity-slots/{slotId}/flashcards | 고도화 | `feature/activity-flashcard-list` |
| ACT-API-002 | 채점형 퀴즈 시작 | POST /v1/games/{gameId}/activity-slots/{slotId}/quiz-attempts | MVP · 2단계 | `feature/activity-quiz-start` |
| ACT-API-003 | 타이머 O/X 답안 처리 | POST /v1/games/{gameId}/quiz-attempts/{attemptId}/questions/{questionId}/answers | MVP · 2단계 | `feature/activity-quiz-ox-answer` |
| ACT-API-004 | 4지선다 답안 처리 | (ACT-API-003과 같은 URI) | MVP · 2단계 | `feature/activity-quiz-choice-answer` |
| ACT-API-005 | 주관식 답안 처리 | (ACT-API-003과 같은 URI) | MVP · 3단계 | `feature/activity-quiz-essay-answer` |
| ACT-API-006 | 만점 보너스 지급 | 내부 | MVP · 3단계 | `feature/activity-quiz-perfect-bonus` |
| ACT-API-007 | 퀴즈 종료 및 기본 성장 반영 | 내부 | MVP · 3단계 | `feature/activity-quiz-finish` |
| ACT-API-008 | 아르바이트 재화 반영 | 내부 | MVP · 3단계 | `feature/activity-part-time-reward` |
| ACT-API-009 | 휴식 처리 | POST /v1/games/{gameId}/activity-slots/{slotId}/rest-completions | MVP · 1단계 | `feature/activity-rest` |
| ACT-API-010 | 간식 주기 | POST /v1/games/{gameId}/snacks | 고도화 | `feature/activity-snack` |
| ACT-API-011 | 진행 중 행동칸 조회(이어 풀기) | GET /v1/games/{gameId}/activity-slots/{slotId} | MVP · 2단계 | `feature/activity-slot-detail` |
| ACT-API-012 | 스트레스 방어권 켜기·끄기 | PUT /v1/games/{gameId}/stress-shield | 고도화 | `feature/activity-stress-shield` |
| ACT-API-013 | 인벤토리 조회 | GET /v1/inventory | 고도화 | `feature/activity-inventory` |

### 일정 (SCH)

| API ID | 기능 | 메서드 · URI | 범위 · 단계 | 브랜치명 |
| --- | --- | --- | --- | --- |
| SCH-API-001 | 월간 활동 편성 | PUT /v1/games/{gameId}/years/{year}/months/{month}/schedule | MVP · 1단계 | `feature/schedule-monthly-plan` |
| SCH-API-002 | 월간 진행 전환 | 내부 | MVP · 4단계 | `feature/schedule-month-transition` |
| SCH-API-003 | 연차 진행 전환 | 내부 | MVP · 4단계 | `feature/schedule-year-transition` |
| SCH-API-004 | 다음 소주제로 넘기기 | POST /v1/games/{gameId}/subjects/{documentId}/subtopic-advances | 고도화 | `feature/schedule-subtopic-advance` |
| SCH-API-005 | 소주제 넘김 설정 | PUT /v1/games/{gameId}/settings/subtopic-advance | 고도화 | `feature/schedule-subtopic-advance-setting` |

### 관계 (REL)

| API ID | 기능 | 메서드 · URI | 범위 · 단계 | 브랜치명 |
| --- | --- | --- | --- | --- |
| REL-API-001 | 감정 상태 판정 | 내부 | MVP · 2단계 | `feature/relationship-emotion` |
| REL-API-002 | 딸 챗봇 질문 | POST /v1/games/{gameId}/chat/messages | MVP · 3단계 | `feature/relationship-chat` |
| REL-API-003 | 미접속 호감도 반영 | 내부 | 고도화 | `feature/relationship-absence-affection` |
| REL-API-004 | 가출 판정 | 내부 | MVP · 2단계 | `feature/relationship-runaway-judge` |
| REL-API-005 | 복귀 처리 | POST /v1/games/{gameId}/runaway/return | MVP · 3단계 | `feature/relationship-runaway-return` |

### 수확제 (FES)

공통 URI 앞부분: `/v1/games/{gameId}/years/{year}/festival`

| API ID | 기능 | 메서드 · URI | 범위 · 단계 | 브랜치명 |
| --- | --- | --- | --- | --- |
| FES-API-001 | 연간 수확제 종목 선택 | POST …/selections | MVP · 1단계 | `feature/festival-event-select` |
| FES-API-001-GET | 수확제 종목 조회 | GET …/events | MVP · 1단계 | `feature/festival-event-list` |
| FES-API-002 | 스피드 빙고 선택 결과 제출 | POST …/matches/{matchId}/speed-bingo/submissions | MVP · 2단계 | `feature/festival-speed-bingo-submit` |
| FES-API-002-GET | 스피드 빙고 콘텐츠 조회 | GET …/matches/{matchId}/speed-bingo | MVP · 2단계 | `feature/festival-speed-bingo` |
| FES-API-003 | 핀포인트 답 제출 | POST …/matches/{matchId}/pinpoint/submissions | MVP · 2단계 | `feature/festival-pinpoint-submit` |
| FES-API-003-GET | 핀포인트 문제 조회 | GET …/matches/{matchId}/pinpoint | MVP · 2단계 | `feature/festival-pinpoint` |
| FES-API-004 | 스피드벨 타격 제출 | POST …/matches/{matchId}/speed-bell/strikes | MVP · 3단계 | `feature/festival-speed-bell-strike` |
| FES-API-004-GET | 스피드벨 카드 조회 | GET …/matches/{matchId}/speed-bell | MVP · 3단계 | `feature/festival-speed-bell` |
| FES-API-005 | 워드 퍼즐 결과 제출 | POST …/matches/{matchId}/word-puzzle/submissions | MVP · 3단계 | `feature/festival-word-puzzle-submit` |
| FES-API-005-GET | 워드 퍼즐 문제 조회 | GET …/matches/{matchId}/word-puzzle | MVP · 3단계 | `feature/festival-word-puzzle` |
| FES-API-006 | 수확제 등급 및 보상 반영 | 내부 | MVP · 3단계 | `feature/festival-result-reward` |
| FES-API-007 | 수확제 건너뛰기 | POST …/skips | MVP · 2단계 | `feature/festival-skip` |
| FES-API-008 | 토너먼트 대진 조회 | GET …/bracket | MVP · 1단계 | `feature/festival-bracket` |
| FES-API-009 | 대진 및 상대 생성 | 내부 | MVP · 1단계 | `feature/festival-bracket-generate` |
| FES-API-010 | 수확제 문제 다시 만들기 | POST …/content-retries | MVP · 3단계 | `feature/festival-content-retry` |
| FES-API-011 | 수확제 경기 기권 | POST …/matches/{matchId}/forfeits | 고도화 | `feature/festival-forfeit` |

### 엔딩 (END)

| API ID | 기능 | 메서드 · URI | 범위 · 단계 | 브랜치명 |
| --- | --- | --- | --- | --- |
| END-API-001 | 엔딩 판정 및 잠금 표시 | 내부 | MVP · 3단계 | `feature/ending-judge` |
| END-API-002 | 엔딩 결과 조회 | GET /v1/games/{gameId}/ending | MVP · 3단계 | `feature/ending-result` |
| END-API-003 | 엔딩 후 과목 자료 처리 | 내부 | 고도화 | `feature/ending-document-cleanup` |

### 디버그 (DBG)

| API ID | 기능 | 메서드 · URI | 범위 · 단계 | 브랜치명 |
| --- | --- | --- | --- | --- |
| DBG-API-001 | 연차·월 이동 | POST /v1/debug/games/{gameId}/time-jumps | MVP · 4단계 | `feature/debug-time-jump` |
| DBG-API-002 | 수치 주입 | PUT /v1/debug/games/{gameId}/stats | MVP · 2단계 | `feature/debug-stat-inject` |
| DBG-API-003 | 가출·엔딩 판정 실행 | POST /v1/debug/games/{gameId}/judgments | MVP · 4단계 | `feature/debug-judgment` |
| DBG-API-004 | 수확제 부문 실행 | POST /v1/debug/games/{gameId}/festival-runs | MVP · 4단계 | `feature/debug-festival-run` |

### AI 연동 (AI)

- AI-API-006(콜백)만 backend에서 구현. 나머지는 ai(FastAPI) 저장소에서 구현하며 같은 브랜치명을 씀
- backend에서 AI를 부르는 코드는 그 AI를 쓰는 API의 브랜치에서 작성 (예: AI-API-007 호출은 `feature/activity-quiz-essay-answer`)

| API ID | 기능 | 메서드 · URI | 범위 · 단계 | 저장소 | 브랜치명 |
| --- | --- | --- | --- | --- | --- |
| AI-API-001 | 학습 자료 원문 분할 및 임베딩 | POST /internal/ai/v1/document-indexing | MVP · 2단계 | ai | `feature/ai-document-indexing` |
| AI-API-002 | 핵심 개념 및 관계 추출 | POST /internal/ai/v1/concept-extractions | MVP · 1단계 | ai | `feature/ai-concept-extraction` |
| AI-API-003 | 소주제 학습 콘텐츠 생성 | POST /internal/ai/v1/subtopic-content-generations | MVP · 2단계 | ai | `feature/ai-subtopic-content` |
| AI-API-004 | 수확제 콘텐츠 생성 | POST /internal/ai/v1/festival-content-generations | MVP · 3단계 | ai | `feature/ai-festival-content` |
| AI-API-005 | 챗봇 답변·근거 생성 | POST /internal/ai/v1/chat-responses | MVP · 3단계 | ai | `feature/ai-chat-response` |
| AI-API-006 | 자료 처리 완료 콜백 | POST /internal/v1/ai-callbacks/document-processing | MVP · 2단계 | backend | `feature/integration-ai-callback` |
| AI-API-007 | 주관식 AI 채점 | POST /internal/ai/v1/subjective-gradings | MVP · 3단계 | ai | `feature/ai-subjective-grading` |
| AI-API-008 | 주관식 추가 문항 생성 | POST /internal/ai/v1/subjective-question-generations | 고도화 | ai | `feature/ai-subjective-question` |

### 상점·랭킹·구독 (SHP, RNK, SUB) — 전체 고도화

| API ID | 기능 | 메서드 · URI | 브랜치명 |
| --- | --- | --- | --- |
| SHP-API-001 | 상점 목록 조회 | GET /v1/games/{gameId}/shops/{shopType}/products | `feature/shop-product-list` |
| SHP-API-002 | 인게임 상품 구매 | POST /v1/games/{gameId}/shops/{shopType}/purchases | `feature/shop-purchase` |
| SHP-API-003 | 보따리 확률 조회 | GET /v1/games/{gameId}/bundles/odds | `feature/shop-bundle-odds` |
| SHP-API-004 | 보따리 구매·개봉 | POST /v1/games/{gameId}/bundles/purchases | `feature/shop-bundle-purchase` |
| SHP-API-005 | 아이템 사용 | POST /v1/games/{gameId}/items/{itemId}/uses | `feature/shop-item-use` |
| SHP-API-006 | 방 조회 | GET /v1/games/{gameId}/room | `feature/shop-room` |
| SHP-API-007 | 가구 배치 | PUT /v1/games/{gameId}/room/slots/{slot} | `feature/shop-room-furniture` |
| SHP-API-008 | 옷장 조회 | GET /v1/wardrobe | `feature/shop-wardrobe` |
| SHP-API-009 | 외형 적용 | PUT /v1/games/{gameId}/appearance | `feature/shop-appearance-apply` |
| RNK-API-001 | 그룹 랭킹 조회 | GET /v1/rankings/my-group | `feature/ranking-group` |
| RNK-API-002 | 티어·그룹 편성 및 월간 초기화 | 내부 | `feature/ranking-monthly-reset` |
| SUB-API-001 | 월간 구독 혜택 적용 | 내부 | `feature/subscription-benefit` |
| SUB-API-002 | 구독 만료 시 유지 과목 선택 | PUT /v1/documents/active-selection | `feature/subscription-active-document` |
| SUB-API-003 | 구독 신청(모의 결제) | POST /v1/subscriptions | `feature/subscription-apply` |
