# 프로젝트 패키지 구조 및 파일 관리 규칙

PARENTING BY STUDY 백엔드에서 새 파일을 만들 때는 담당 도메인과 하위 기능을 먼저 정하고, 클래스의 역할에 따라 계층을 선택한다. 명명 규칙과 다른 담당자 영역의 변경 절차는 [AGENTS.md](../AGENTS.md)를 따른다.

## 1. 기본 구조

운영 코드는 `src/main/java/com/parentingbystudy/backend`에 둔다. 아래 패키지 경로는 루트 패키지 `com.parentingbystudy.backend`를 기준으로 한다.

### 전체 패키지 구조

```text
com.parentingbystudy.backend/
├── BackendApplication.java
├── global/
│   ├── common/
│   ├── config/
│   ├── error/
│   ├── idempotency/
│   ├── security/
│   └── time/
├── integration/
│   ├── ai/
│   │   ├── client/
│   │   ├── controller/
│   │   └── dto/
│   └── oauth/
│       ├── client/
│       └── dto/
├── auth/
│   └── oauth/
├── member/
├── daughter/
│   ├── core/
│   └── appearance/
├── document/
│   ├── cleanup/
│   ├── controller/
│   ├── dto/
│   ├── entity/
│   ├── preset/
│   ├── repository/
│   ├── scheduler/
│   ├── service/
│   └── storage/
├── learning/
│   ├── content/
│   ├── hint/
│   └── progress/
├── schedule/
├── activity/
│   ├── core/
│   ├── care/
│   ├── flashcard/
│   └── quiz/
├── relationship/
├── festival/
│   ├── core/
│   ├── bracket/
│   ├── content/
│   ├── play/
│   └── result/
├── ending/
├── subscription/
├── shop/
├── item/
├── room/
├── ranking/
└── debug/
    ├── controller/
    └── service/
```

반복되는 계층은 일부 생략했다. 빈 패키지는 구현할 코드의 위치를 나타내며, 아래 표는 각 패키지가 담당할 역할을 설명한다.

## 2. 공통 패키지

| 위치 | 역할 |
| --- | --- |
| `global/config` | CORS, JPA, RestClient 등 Spring 공통 설정 |
| `global/security` | 인증 필터, JWT 발급·검증, SecurityConfig |
| `global/error` | ErrorCode, 공통 예외, 전역 예외 처리 |
| `global/idempotency` | 멱등성 키 저장·검증 및 중복 요청 처리 |
| `global/common` | 공통 응답 형식, 공통 엔티티 필드 등 여러 도메인이 공유하는 요소 |
| `global/time` | 한국 시간대와 현재 시각 처리 공통화 |

- 특정 도메인의 비즈니스 로직은 해당 도메인에 둔다.
- 공통 클래스를 추가하기 전에 같은 역할을 하는 기존 코드가 있는지 확인한다.
- 공통 코드 변경 시 [AGENTS.md](../AGENTS.md)의 작업 경계 및 승인 규칙을 따른다.

## 3. 도메인 패키지

| 도메인 | 하위 기능 또는 보조 패키지 | 담당 기능 |
| --- | --- | --- |
| `auth` | `oauth` | 인증·인가, 로그인 및 로그아웃, 소셜 로그인 |
| `member` | — | 회원 정보, 계정 및 금화 관리 |
| `daughter` | `core`, `appearance` | 딸 생성, 스탯, 상태 및 외형 관리 |
| `document` | `storage`, `scheduler`, `preset`, `cleanup` | 학습 자료 업로드, 저장 및 처리 상태 관리, 고정 주제 프리셋, 원본 정리 |
| `learning` | `content`, `progress`, `hint` | 학습 콘텐츠 및 진도 관리, 퀴즈 힌트 |
| `schedule` | — | 월간 일정 편성 및 진행 관리 |
| `activity` | `core`, `care`, `flashcard`, `quiz` | 행동 처리, 휴식, 간식, 플래시카드 및 퀴즈 |
| `relationship` | — | 감정, 호감도, 대화, 가출 및 복귀 |
| `festival` | `core`, `bracket`, `content`, `play`, `result` | 수확제 진행, 대진, 콘텐츠 및 결과 관리 |
| `ending` | — | 엔딩 조건 판정 및 결과 관리 |
| `subscription` | — | 구독 신청 및 혜택 관리 |
| `shop` | — | 상품 조회·구매 및 보따리 |
| `item` | — | 인벤토리 조회 및 아이템 사용 |
| `room` | — | 방 조회 및 가구 배치 |
| `ranking` | — | 랭킹 조회 및 월간 편성 |
| `debug` | — | 개발 및 테스트용 디버그 기능 |

- 다른 도메인의 엔티티는 ID로만 참조한다. 다른 도메인의 Repository를 직접 호출해 데이터를 변경하거나 업무 규칙을 중복 구현하지 않고 해당 도메인의 Service를 호출한다.
- 예를 들어 퀴즈 결과로 딸의 스탯과 금화를 변경할 때는 각각 `daughter`와 `member`의 Service를 사용한다. 학습 진도는 `learning/progress`의 Service에서 변경한다.
- 다른 담당자의 도메인 코드를 수정해야 하면 [AGENTS.md](../AGENTS.md)의 작업 경계 및 승인 규칙을 따른다.

## 4. 계층별 패키지

| 위치 | 역할 |
| --- | --- |
| `controller` | HTTP 요청 수신, 입력값 검증, Service 호출 및 응답 반환 |
| `service` | 비즈니스 규칙 실행, 처리 순서 및 트랜잭션 관리 |
| `dto/request` | API 요청 데이터 정의 |
| `dto/response` | API 응답 데이터 정의 |
| `entity` | JPA 엔티티와 데이터베이스 테이블 매핑 |
| `repository` | Spring Data JPA를 통한 데이터 조회·저장·수정·삭제 |

### Controller

- 필요한 경우 `@Valid`로 요청 DTO를 검증한다. 비즈니스 로직과 데이터 접근은 Service에 위임한다.
- 사용자용, 서버 간 통신용(SERVICE), 개발자용(DEV) 컨트롤러를 분리한다.

### Service

- 트랜잭션 경계를 정하고 Repository를 통해 데이터에 접근한다.
- Service 안에서 엔티티를 응답 DTO로 변환한다. HTTP 요청·응답 객체에 직접 의존하지 않도록 구성한다.
- 외부 서버와 통신할 때는 `integration`의 Client를 사용한다.

### DTO

- 요청 DTO와 응답 DTO를 분리하고 Notion API 명세서의 필드명과 데이터 타입을 따른다.
- 엔티티를 API 요청·응답 객체로 직접 사용하지 않는다.

### Entity

- Notion ERD 정의서의 테이블, 컬럼, 관계 및 제약 조건을 따른다.
- API 응답 형식에 맞추기 위해 엔티티 구조를 임의로 변경하지 않는다.

### Repository

- 데이터 접근을 담당한다. 비즈니스 규칙과 HTTP 요청·응답 처리 로직을 작성하지 않는다.

## 5. 하위 패키지 구성

### 기본 도메인

기본 도메인은 `{도메인}/{계층}` 구조를 사용한다.

```text
auth/
├── controller/
├── service/
├── dto/
│   ├── request/
│   └── response/
├── entity/
└── repository/
```

### 하위 기능이 있는 도메인

`daughter`, `activity`, `festival`, `learning`은 `{도메인}/{하위 기능}/{계층}` 구조를 사용한다. 아래 예시에서는 `quiz`의 계층만 펼쳐 표시한다.

```text
activity/
├── core/
├── care/
└── quiz/
    ├── controller/
    ├── service/
    ├── dto/
    │   ├── request/
    │   └── response/
    ├── entity/
    └── repository/
```

- 특정 하위 기능에서만 사용하는 클래스는 해당 기능 패키지에 둔다.
- `core`가 있는 도메인에서는 하위 기능이 공유하는 코드를 `core`에 둔다. `learning`은 기존 `content`와 `progress` 구분을 따른다.

### 예외 구조

- `document`는 기본 계층과 보조 패키지를 함께 사용한다. 파일 저장 클래스는 `document/storage`에, 처리 상태 재확인 등 예약 작업은 `document/scheduler`에, 예약 작업을 포함한 원본 정리 클래스는 `document/cleanup`에 직접 둔다. 세 패키지 안에 계층을 다시 만들지 않는다.
- `debug`는 기존 `controller`와 `service`를 사용한다. 기능별로 컨트롤러를 분리하고 운영 프로필에서는 비활성화한다.
- `scheduler`, `event`, `policy` 등 선택 패키지는 필요한 경우에만 추가한다.
- `auth/oauth`와 `document/preset`은 하위 기능 패키지로 보고 그 안에 필요한 계층을 둔다. `global/time`은 계층 없이 클래스를 직접 둔다.

## 6. 외부 서버 연동 패키지

| 위치 | 역할 |
| --- | --- |
| `integration/ai/client` | FastAPI 호출 및 HTTP 통신 |
| `integration/ai/controller` | AI 서버 콜백 수신 |
| `integration/ai/dto` | AI 서버와 주고받는 요청·응답 및 콜백 데이터 정의 |
| `integration/oauth/client` | 소셜 로그인 제공자 호출 |
| `integration/oauth/dto` | 소셜 로그인 제공자와 주고받는 데이터 정의 |

- 외부 서버 호출은 `integration`에서 관리한다. 도메인 Service에서 RestClient를 직접 호출하지 않는다.
- FastAPI를 호출하는 Client는 API별로 클래스를 분리한다.
- AI 연동 DTO와 사용자 대상 API DTO를 구분한다. 서버 간 요청·응답 형식은 Notion API 명세서를 따른다.
- 콜백 수신 이후의 비즈니스 로직은 해당 도메인의 Service에서 처리한다.
- 외부 서버의 인증 정보와 접속 주소를 코드에 하드코딩하지 않는다.

## 7. 설정 및 리소스 파일

아래 경로는 백엔드 저장소 루트를 기준으로 한다.

| 위치 | 역할 |
| --- | --- |
| `src/main/resources/application.yaml` | 공통 환경 설정 |
| `src/main/resources/application-local.yaml` | 로컬 개발 환경 설정 |
| `src/main/resources/application-prod.yaml` | 운영 환경 설정 |
| `src/main/resources/db/migration` | Flyway 마이그레이션 SQL |
| `build.gradle` | 프로젝트 빌드 및 의존성 관리 |
| `gradle/wrapper/gradle-wrapper.properties` | Gradle Wrapper 배포 버전 및 다운로드 설정 |

- 환경별 설정은 해당 프로필 파일에서 관리한다. 비밀번호, API 키, 토큰은 환경 변수로 관리한다.
- 스키마 변경은 Flyway 마이그레이션 파일로 관리한다. 파일명은 `V{번호}__{설명}.sql` 형식을 따른다.

## 8. 테스트 코드 위치

- 테스트 코드는 `src/test/java/com/parentingbystudy/backend` 아래에 대상 클래스와 같은 패키지 구조로 작성한다.
- 새 테스트 클래스명은 기본적으로 `{클래스명}Test` 형식을 사용한다.
- 기존 공통 테스트 설정과 `TestcontainersConfiguration`을 우선 활용한다.

### 작성 예시

```text
src/
├── main/java/com/parentingbystudy/backend/
│   └── document/service/DocumentService.java
└── test/java/com/parentingbystudy/backend/
    └── document/service/DocumentServiceTest.java
```

## 9. 파일 및 패키지 관리 원칙

- 새 파일을 만들기 전에 같은 역할을 하는 파일과 유사한 구현 사례를 확인한다.
- 필요한 클래스와 패키지만 생성한다. 사용하지 않는 빈 클래스를 미리 만들지 않는다.
- 기존 클래스나 패키지의 이름과 위치를 임의로 바꾸지 않는다. 작업 범위 밖의 파일을 이동, 수정 또는 삭제하지 않는다.
- 패키지 구조가 변경되면 관련 문서도 함께 갱신한다.

### .gitkeep 관리

- `.gitkeep`은 빈 디렉터리를 Git에 유지하기 위한 파일이다.
- 디렉터리에 첫 번째 실제 파일을 만들 때 같은 디렉터리의 `.gitkeep`을 제거한다.
- 다른 디렉터리의 `.gitkeep`이나 기존 빈 디렉터리는 임의로 삭제하지 않는다.
