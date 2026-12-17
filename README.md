# PARENTING BY STUDY - Backend

학습 자료로 딸을 키우는 학습 게임 PARENTING BY STUDY의 Spring Boot 서버입니다.

## 관련 저장소
| 저장소 | 역할 |
|---|---|
| backend | 회원, 게임 상태, 학습 기록, AI 서버 연동 (이 저장소) |
| frontend | React + Vite 화면 |
| ai | FastAPI 자료 분석, 학습 콘텐츠 생성, 채점, 챗봇 |

로컬에서는 작업 폴더 아래에 저장소를 나란히 clone합니다.

```
parenting-by-study/
├── backend/
├── frontend/
└── ai/
```

## 기술 스택
Java 21 · Spring Boot 4.1.3 · Gradle · PostgreSQL(pgvector) · Flyway · jjwt · Testcontainers

## 시작하기

### 1. 준비물
- JDK 21
- Docker (테스트와 로컬 DB 실행에 필요)

### 2. 환경 변수
```bash
cp .env.example .env
```
`.env`에 각자 값을 채웁니다. `.env`는 Git에 올리지 않습니다.

DB 접속 정보는 `.env`가 아닌 **IntelliJ 환경 변수**로 넣습니다.
- IntelliJ 환경 변수: `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USER`, `DB_PASSWORD`
- 위치: Run > Edit Configurations > Modify options > Environment variables
- IntelliJ 실행 버튼으로 켤 때만 적용됩니다. 터미널 `./gradlew bootRun`에는 적용되지 않습니다.

### 3. 실행
```bash
# 로컬 DB를 직접 띄운 경우 (기본 프로필 local)
./gradlew bootRun

# DB 없이 Testcontainers로 바로 실행
./gradlew bootTestRun
```
헬스 체크: `http://localhost:8080/actuator/health`

### 4. 테스트
```bash
./gradlew test
```

## 프로필
| 프로필 | 용도 |
|---|---|
| local | 개인 개발 환경 (기본값) |
| prod | 배포 환경, `SPRING_PROFILES_ACTIVE=prod` |

## 패키지 구조 (MVP)
```
com.parentingbystudy.backend
├─ global        config, security, error, idempotency, common
├─ auth          이메일 로그인, 회원가입, 로그아웃
├─ member        진입 화면, 금화 잔액
├─ daughter      core: 딸 생성·메인 조회 / appearance: 성장 외형
├─ document      자료 업로드와 처리 상태 (storage, scheduler)
├─ learning      content: 노트·문항 조회 / progress: 진도
├─ schedule      월간 편성, 월·연차 전환
├─ activity      core: 행동칸 공통 흐름 / care: 휴식 / quiz: 퀴즈
├─ relationship  감정, 대화, 가출·복귀
├─ festival      수확제 core: 공통 / bracket, content, play, result
├─ ending        엔딩 판정과 결과
├─ debug         시연용 개발자 도구
└─ integration   ai: FastAPI 호출과 콜백
```
각 기능 폴더 안은 `controller`, `service`, `dto/request`, `dto/response`, `entity`, `repository`로 나눕니다.
activity, daughter, festival은 공통 기능을 `core/`에, 세부 기능을 각 하위 폴더에 둡니다.
고도화 기능(구독, 상점, 아이템, 랭킹 등)은 구현할 때 추가합니다.
`.gitkeep`은 빈 폴더를 Git에 올리기 위한 빈 파일입니다. 그 폴더에 첫 파일(클래스, SQL 등)을 만들 때 함께 지웁니다.

## DB 마이그레이션
테이블 변경은 `src/main/resources/db/migration`에 `V{번호}__{설명}.sql` 파일을 추가합니다. 이미 적용된 파일은 수정하지 않습니다.

## 문서
- `docs/` 폴더: 저장소 안 상세 규칙 문서. AI 에이전트는 AGENTS.md와 함께 `docs/`의 모든 `.md` 파일을 읽고 작업합니다
  - [docs/git-convention.md](docs/git-convention.md): 커밋·PR·브랜치 규칙과 API별 브랜치명
- TODO: 노션 기획, 기능 명세서, API 명세서, ERD 링크

## 협업 규칙

### 브랜치 규칙

- **API 명세 1개당 작업 브랜치를 최소 1개 생성합니다.** 서로 다른 API는 각각 별도 브랜치에서 작업합니다.
- 최신 `develop`에서 작업 브랜치를 만들고 GitHub PR을 통해 `develop`에 병합합니다. `main`에는 직접 커밋하지 않습니다.
- `main`은 최종 구현 완료 시 `develop`에서 한 번만 머지합니다. 그 전까지 모든 작업은 `develop`에 병합합니다.
- **병합한 브랜치는 재사용하지 않습니다.** 같은 API라도 병합 후 추가 구현, 오류 수정, 리팩토링 등 후속 작업을 할 때마다 최신 `develop`에서 새 이름으로 브랜치를 만듭니다.
- 브랜치명은 `타입/도메인-작업내용` 형식으로 작성하고 영문 소문자와 하이픈을 사용합니다.
  - `feature`: 새 기능(API) 구현
  - `fix`: 머지 후 오류 수정
  - `refactor`: 동작을 유지하는 코드 구조 개선
  - `docs`: 문서 수정
  - `chore`: 설정·빌드 등 기타 작업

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
| `chore/project-config` | 프로젝트 환경 설정 |

### 커밋·PR
- 커밋: `타입: 한글 작업 내용` (예: `feat: 학습 자료 업로드 API 추가`)
- PR 제목: 커밋 형식 + 기능 ID (예: `feat: 학습 자료 업로드 API 추가 (DOC-001)`)
- 자세한 규칙과 API별 브랜치명: [docs/git-convention.md](docs/git-convention.md) (노션 Ground Rule 기준)
