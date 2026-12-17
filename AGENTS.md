# AGENTS.md

PARENTING BY STUDY 백엔드(Spring Boot) 저장소에서 작업하는 AI 에이전트를 위한 규칙입니다.
팀원마다 다른 AI 에이전트를 써도 같은 구조와 스타일로 코드를 만들기 위한 기준입니다.

## 프로젝트 개요
- 학습 자료를 올리면 AI가 학습 콘텐츠를 만들고, 딸을 키우는 게임으로 학습하는 서비스
- 저장소 구성: backend(이 저장소), frontend(React + Vite), ai(FastAPI)
- 현재 범위는 MVP입니다. API 명세서에서 담당자가 배정된 API만 구현합니다

## 기준 문서
- 작업을 시작하기 전에 이 파일과 함께 `docs/` 폴더의 모든 `.md` 파일을 읽습니다. `docs/`의 규칙도 이 파일과 같은 효력을 가집니다
  - `docs/git-convention.md`: 커밋·PR·브랜치 규칙과 API별 브랜치명
- 노션이 최신 기준입니다. 저장소 문서와 노션이 다르면 노션을 따르고, 차이를 작업 결과에 알려 주세요
- 참고 순서: API 명세서(경로·요청·응답·ErrorCode) → ERD(테이블·컬럼) → 기능 명세서 → 기획서
- 용어는 노션 [용어 정리집](https://app.notion.com/p/9630e566362583a496d681b421fcd7a3)을 따릅니다 (TODO: 정리집 작성 후 아래 용어 표와 맞추기)

## 서버 간 책임
| 서버 | 담당 |
|---|---|
| backend (Spring Boot) | 회원·세션, 게임 규칙, 스탯·금화·보상 계산, 일정·월 전환, 엔딩 판정, 자료 접근 권한, 학습 진도, AI 서버 호출과 콜백 수신 |
| ai (FastAPI) | LLM 호출, 분석, 청크 분할, 임베딩, 커리큘럼·콘텐츠 생성, 주관식 채점, 검색 |
| frontend (React) | 화면 표시와 입력. 게임 규칙 계산 금지 |

- 이 저장소에는 LLM·임베딩 라이브러리와 API 키를 두지 않습니다. AI 결과는 요청하고, 받은 결과를 저장·조회만 합니다
- 예외: 업로드 시 PDF 쪽수와 텍스트 유무 확인은 이 저장소에서 합니다(AI 아님)

## 기술 스택과 라이브러리
- Java 21, Spring Boot 4.1.3, Gradle
- PostgreSQL + pgvector, Neo4j(ai 서버만 사용)
- 사용 라이브러리는 `build.gradle`에 있는 것만 씁니다. 목록에 없는 라이브러리는 임의로 추가하지 않고 먼저 확인받습니다
  - Web MVC, Validation, RestClient, Actuator
  - Security, jjwt 0.13.0
  - Data JPA, PostgreSQL 드라이버, Flyway
  - Lombok, DevTools
  - 테스트: JUnit 5, Testcontainers(`pgvector/pgvector:pg17`)

## 명령어
- 빌드: `./gradlew build`
- 테스트: `./gradlew test` (Docker 실행 필요)
- 로컬 실행: `./gradlew bootRun` (기본 프로필 local)
- 테스트 컨테이너로 실행: `./gradlew bootTestRun`
- 코드를 바꾼 뒤에는 관련 테스트를 실행하고 결과를 알려 주세요

## 파일 위치 (무엇을 어디에 두는지)
루트 패키지: `com.parentingbystudy.backend`

| 위치 | 두는 것 |
|---|---|
| `global/config` | Spring 설정 클래스(CORS, JPA, RestClient 등) |
| `global/security` | 인증 필터, JWT 발급·검증, SecurityConfig |
| `global/error` | ErrorCode enum, 공통 예외, 전역 예외 처리 |
| `global/idempotency` | 요청 키 저장·검증 |
| `global/common` | 여러 도메인이 쓰는 응답 형식, 공통 엔티티 필드 |
| `{도메인}/controller` | 요청 받기, 입력 검증(@Valid), service 호출, 응답 반환만 |
| `{도메인}/service` | 업무 규칙과 트랜잭션 |
| `{도메인}/dto/request`, `dto/response` | API 요청·응답 형식. 엔티티를 응답으로 직접 내보내지 않음 |
| `{도메인}/entity` | JPA 엔티티 |
| `{도메인}/repository` | Spring Data JPA 리포지토리 |
| `integration/ai/client` | FastAPI 호출. AI API마다 클래스 하나 |
| `integration/ai/controller` | AI 콜백 수신 |
| `src/main/resources/db/migration` | Flyway SQL |

- 도메인: auth, member, daughter(core, appearance), document(storage, scheduler), learning(content, progress), schedule, activity(core, care, quiz), relationship, festival(core, bracket, content, play, result), ending, debug
- 하위 기능이 있는 도메인(activity, daughter, festival, learning)은 기능 폴더(`core/`, `care/` 등) 안에 위 계층 폴더를 둡니다. 공통은 `core/`
- document의 `storage`, `scheduler`는 계층 폴더 없이 클래스만 두는 도우미입니다
- 선택 폴더(`scheduler`, `event`, `policy`)는 실제로 필요할 때만 만듭니다
- 다른 서버 호출은 `integration`에만 둡니다. 도메인 service에서 RestClient를 직접 쓰지 않습니다
- `.gitkeep`은 빈 폴더를 Git에 올리기 위한 빈 파일입니다. 그 폴더에 첫 파일(클래스, SQL 등)을 만들 때 함께 지웁니다

## 이름 규칙
| 대상 | 규칙 | 예 |
|---|---|---|
| 패키지 | 소문자 한 단어 | `activity.quiz` |
| 클래스 | PascalCase + 역할 접미사 | `QuizController`, `QuizService`, `QuizRepository` |
| 엔티티 | PascalCase, 접미사 없음 | `Member`, `Daughter` |
| DTO | 기능 + `Request` / `Response` | `QuizSubmitRequest`, `QuizResultResponse` |
| 메서드·변수 | camelCase | `submitAnswer`, `goldBalance` |
| 상수·enum 값 | UPPER_SNAKE_CASE | `MAX_RETRY`, `IN_PROGRESS` |
| 테이블·컬럼 | ERD 그대로 snake_case, `tbl_` 접두사 | `tbl_member.gold_balance` |
| 마이그레이션 | `V{번호}__{설명}.sql` | `V1__init.sql` |

## API 형식 (모든 서버 공통)
- JSON 필드명은 camelCase입니다. ai 서버(FastAPI)와 주고받는 내부 API도 camelCase입니다. 예: `documentId`, `statusUrl`
- API 경로와 ErrorCode 이름은 노션 API 명세서와 똑같이 씁니다. 예: `/v1/games/{gameId}`, `GAME_*`
- 패키지 이름은 daughter지만 API 경로는 `/v1/games`를 그대로 씁니다
- 오류 응답 형식:
  ```json
  { "statusCode": 400, "businessCode": "INVALID_INPUT", "message": "입력값을 확인해 주세요.", "fieldErrors": [] }
  ```
  `fieldErrors[]`는 입력 오류일 때만 채웁니다
- 상태·종류 값은 영문 코드(enum)로 주고받습니다. 화면에 보이는 한글 이름은 frontend가 정합니다. DB·API에 한글 표시명을 섞지 않습니다

## 용어
같은 개념은 아래 이름만 씁니다.

| 한글 | 코드 이름 | 쓰지 않는 이름 |
|---|---|---|
| 딸 | `daughter` (API 경로는 `games`) | character, child |
| 자료·과목 | `document` | file, material, subject(경로 `subjects/{documentId}` 제외) |
| 소주제 | `subtopic` | chapter, unit |
| 단원(자료 원문의 장) | `unit` | chapter |
| 정리 노트 | `note` | report, summary |
| 금화 | `gold` | coin, money |
| 수확제 | `festival` | tournament, contest |
| 진도 | `progress` | status |

## 코드 규칙
- 들여쓰기·줄바꿈·import 순서는 IntelliJ 기본 포매터(Ctrl+Alt+L)에 맡깁니다. 손으로 맞추지 않습니다
- 트랜잭션 경계는 service에 둡니다. controller에 업무 로직을 넣지 않습니다
- 엔티티는 service 안에서 DTO로 바꿔 반환합니다 (OSIV 꺼져 있음)
- 다른 도메인의 엔티티는 ID로만 참조합니다. 다른 도메인의 데이터를 바꿀 때는 그 도메인의 service를 호출합니다
- 딸 스탯은 daughter, 금화(`tbl_member.gold_balance`)는 member, 학습 진도는 learning/progress의 service 메서드로만 바꿉니다
- 게임 밸런스 수치(성장량, 보상, 확률, 한도 등)는 코드 중간에 숫자로 쓰지 않습니다. 도메인의 상수 클래스, `application.yaml`의 `app.*`, 또는 DB 기준 데이터 중 한 곳에서만 관리합니다
- 시간대는 Asia/Seoul 기준입니다
- 중복 요청은 `global.idempotency`로 키를 검증합니다. 같은 키에 다른 입력이면 `IDEMPOTENCY_KEY_REUSED`
- 사용자용, 서버 간(SERVICE), 개발자(DEV)용 컨트롤러를 분리합니다
- debug API는 기능마다 컨트롤러 파일을 나누고, prod 프로필에서는 비활성화합니다
- 고도화 기능(구독, 상점, 아이템, 랭킹, 소셜 로그인, 플래시카드 등)은 요청이 있을 때만 구현합니다

좋은 예 / 나쁜 예 (경로·클래스 이름은 설명용 예시이며, 실제 경로는 API 명세서를 따릅니다)
```java
// 나쁜 예: controller에서 규칙 계산, 다른 도메인 엔티티 직접 수정, 숫자 직접 사용
@PostMapping("/v1/games/{gameId}/quizzes/{quizId}/submit")
public Member submit(...) {
    Member member = memberRepository.findById(memberId).orElseThrow();
    member.setGoldBalance(member.getGoldBalance() + 30);
    return member;
}

// 좋은 예: controller는 전달만, 규칙은 service, 금화는 member 서비스로, 수치는 상수로
@PostMapping("/v1/games/{gameId}/quizzes/{quizId}/submit")
public QuizResultResponse submit(@PathVariable Long gameId, @Valid @RequestBody QuizSubmitRequest request) {
    return quizService.submit(gameId, request);
}

// QuizService
@Transactional
public QuizResultResponse submit(Long gameId, QuizSubmitRequest request) {
    QuizResult result = grade(request);
    memberService.addGold(memberId, QuizConstants.PART_TIME_GOLD);
    return QuizResultResponse.from(result);
}
```

## 주석 규칙
- 주석은 한글로 씁니다
- 코드를 읽으면 알 수 있는 "무엇"은 쓰지 않고, "왜"만 씁니다. 예: 기획 의도, 예외 처리 이유, 명세서와 다르게 한 이유
- 근거가 노션에 있으면 ID를 남깁니다. 예: `// 무료 힌트는 가입 시각 기준 24시간마다 충전 (GAM-007)`
- Javadoc은 service의 public 메서드 중 이름만으로 규칙을 알 수 없는 것에만 씁니다. controller, DTO, 엔티티, getter에는 쓰지 않습니다
- 코드를 바꾸면 관련 주석도 함께 고칩니다. 지운 코드를 주석으로 남기지 않습니다

## 데이터베이스
- 모든 테이블(ai 서버가 쓰는 청크·임베딩 테이블 포함)은 이 저장소의 Flyway 마이그레이션으로 관리합니다. 테이블 생성 SQL만 관리하고 AI 처리는 하지 않습니다
- 이미 적용된 마이그레이션 파일은 수정하지 말고 새 파일을 추가합니다
- `ddl-auto`는 `validate`입니다. `update`, `create`는 쓰지 않습니다
- 테이블·컬럼 이름은 ERD를 따릅니다

## 설정과 비밀값
- `application.yaml`(공통) + `application-local.yaml` + `application-prod.yaml`
- 비밀값은 `.env` 또는 환경 변수로만 넣고 `${VAR_NAME}`으로 참조합니다. yaml에 실제 값을 쓰지 않습니다
- 새 환경 변수를 추가하면 `.env.example`에도 이름을 추가합니다
- `.env`, 키, 토큰을 커밋하거나 로그에 출력하지 않습니다

## AI 서버 연동
- 업로드 PDF 쪽수·텍스트 유무 확인은 이 저장소에서 합니다. 업로드 API가 413 `PDF_PAGE_LIMIT_EXCEEDED`, 422 `PDF_TEXT_UNREADABLE`을 바로 응답해야 하기 때문입니다. 텍스트 추출 결과는 저장하지 않습니다
- 파일 용량: multipart 상한 50MB, 무료 10MB·유료 50MB는 `app.document.*` 값으로 service에서 검사해 413 `FILE_TOO_LARGE`
- 채팅 답변과 주관식 채점은 동기, 자료 분석과 수확제 생성은 비동기
- 3회 실패 시 503을 반환합니다
- 콜백: `/internal/v1/ai-callbacks/document-processing`. 서비스 토큰(비어 있으면 거부)과 처리 시도 ID를 확인합니다
- ai 서버는 결과를 PostgreSQL에 먼저 저장한 뒤 콜백합니다. 콜백과 10분 주기 재확인은 같은 처리 시도 ID로 한 번만 반영합니다

## 작업 경계
먼저 확인받을 것
- DB 스키마 변경(마이그레이션 추가), API 계약(경로·요청·응답·ErrorCode) 변경, 의존성 추가·버전 변경
- 새 도메인 추가, 보안 설정 변경

하지 말 것
- `.env`, 키, 토큰 커밋
- 노션에 없거나 확정되지 않은 기획을 임의로 구현
- 적용된 마이그레이션 수정, 테스트 삭제·비활성화로 통과시키기
- 요청받지 않은 도메인 코드 수정

### 다른 담당자 영역 수정 시 경고
담당 범위는 노션 API 명세서의 담당자 기준입니다. 작업 중 다른 담당자의 API·도메인 코드나 공통 코드(`global/`, `integration/`)를 바꿔야 하면, 수정하기 전에 멈추고 아래 형식으로 경고한 뒤 사용자의 답을 기다립니다.

```
⚠️ {담당자}의 {영역} 영역에 영향을 줄 수 있습니다.

* 대상 파일: `{파일명}`
* 변경 사유: {바꾸려는 이유}
* 영향 범위: {담당자}의 {API ID} {영향받는 기능}

{수정 대상}까지 수정해도 될까요?
```

예시
```
⚠️ B 담당자의 자료 업로드 영역에 영향을 줄 수 있습니다.

* 대상 파일: `DocumentService.java`
* 변경 사유: 과목 진도 조회 메서드 추가
* 영향 범위: B 담당자의 GAM-003 업로드 로직

DocumentService까지 수정해도 될까요?
```

## Git
노션 Ground Rule의 컨벤션을 따릅니다 (팀 합의 후 확정 예정). 전체 규칙과 API별 브랜치명은 `docs/git-convention.md` 참고.

### 커밋과 PR 제목

- 커밋 첫 줄과 PR 제목은 모두 `타입: 한글 작업 내용` 형식으로 씁니다. 타입 뒤에는 변경한 기능이나 작업 내용만 적습니다.
- 제목에 `API`라는 단어나 기능 ID·API ID를 넣지 않습니다. 관련 ID와 명세 링크는 PR 본문의 `명세` 항목에 적습니다.
- 타입은 `feat`, `fix`, `docs`, `style`, `refactor`, `test`, `build`, `chore`, `revert`, `del` 중에서 고릅니다.
- 예시 — `feat: 학습 자료 업로드 추가`, `docs: 브랜치와 제목 작성 규칙 정리`

### 브랜치 규칙

- **API 명세 1개당 작업 브랜치를 최소 1개 생성합니다.** 서로 다른 API는 각각 별도 브랜치에서 작업합니다.
- 최신 `develop`에서 작업 브랜치를 만들고 GitHub PR을 통해 `develop`에 병합합니다. `main`에는 직접 커밋하지 않습니다.
- `main`은 최종 구현 완료 시 `develop`에서 한 번만 머지합니다. 그 전까지 모든 작업은 `develop`에 병합합니다.
- **병합한 브랜치는 재사용하지 않습니다.** 같은 API라도 병합 후 추가 구현, 오류 수정, 리팩토링 등 후속 작업을 할 때마다 최신 `develop`에서 새 이름으로 브랜치를 만듭니다.
- 브랜치명은 `타입/도메인-작업내용` 형식으로 작성하고 영문 소문자와 하이픈을 사용합니다.
  - `feature`: 새 기능(API) 구현
  - `fix`: 머지 후 오류 수정
  - `refactor`: 동작을 유지하는 코드 구조 개선
  - `docs/`는 `AGENTS.md`, `README.md`, `docs/` 등 문서만 수정할 때 씁니다. 에이전트 작업 지침이나 개발 환경 설정 방법을 문서로 정리할 때도 `docs/`를 씁니다.
  - `chore/`는 개발 도구나 프로젝트의 실제 설정을 변경하는 등 유지보수 작업에 씁니다.

### 브랜치명 예시

| 브랜치명 | 설명 |
| --- | --- |
| `main` | 최종 결과물 (최종 구현 완료 시 1회 머지) |
| `develop` | 개발 기간 동안 모든 작업을 병합하는 통합 브랜치 |
| `feature/auth-login` | 이메일 로그인 API |
| `feature/auth-signup` | 회원가입 API |
| `feature/document-upload` | 학습 자료 업로드 API (GAM-003) |
| `feature/document-status` | 자료 처리 상태 조회 API (GAM-008) |
| `feature/activity-quiz` | 퀴즈 출제 API |
| `feature/festival-play` | 수확제 종목 진행 API |
| `feature/activity-quiz-submit` | 퀴즈 제출·채점 API |
| `fix/document-file-size` | 머지 후 업로드 용량 검사 오류 수정 |
| `refactor/schedule-service` | 일정 서비스 코드 리팩토링 |
| `docs/readme` | README 수정 |
| `docs/update-agents-md` | AGENTS.md 작업 지침과 관련 문서 수정 |
| `chore/project-config` | 프로젝트 환경 설정 |
