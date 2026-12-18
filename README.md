# PARENTING BY STUDY · Backend

**어쩌다 보니 공부로 육아 중**은 학습 자료로 만든 퀴즈와 활동 결과에 따라 딸의 성장과 진로가 달라지는 육성 게임입니다. Spring Boot 백엔드는 회원·게임 상태와 학습 기록을 관리하고 FastAPI에 자료 분석과 콘텐츠 생성을 요청하는 역할을 맡습니다.

> **현재 개발 상태** · 로컬에서 서버 기동과 헬스 체크를 확인할 수 있으며, [SecurityConfig](src/main/java/com/parentingbystudy/backend/global/security/SecurityConfig.java)에 JWT 인증 및 접근 권한 검사가 구현되어 있습니다. DB 스키마는 Flyway 초기 마이그레이션으로 관리하며, 후속 계정 API가 구현되면 전체 인증 흐름을 검증합니다.

## 처음 실행하기

JDK 21과 실행 중인 Docker가 있으면 Testcontainers로 임시 PostgreSQL을 띄울 수 있습니다. 기존 개발 DB를 사용하려면 [개발 DB로 실행하기](#개발-db로-실행하기)를 참고하세요.

모든 명령은 `gradlew.bat`이 있는 **backend 저장소 루트**에서 실행합니다. Gradle은 저장소에 포함된 Wrapper를 사용합니다.

### 1. 준비 상태 확인

```powershell
java -version
docker info
```

Java 버전이 21이고 Docker 서버 정보가 표시되는지 확인합니다. 첫 실행 시 Gradle과 의존성, `pgvector/pgvector:pg17` 이미지를 내려받을 수 있는 네트워크 환경이 필요합니다.

### 2. 로컬 설정 준비

```powershell
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
```

기존 `.env`는 유지됩니다. [환경 변수](#환경-변수) 표에 따라 필수 항목을 채우세요. 현재 헬스 체크만 확인할 때는 프론트엔드와 AI 서버를 따로 실행할 필요가 없습니다.

### 3. 임시 DB로 실행

```powershell
.\gradlew.bat bootTestRun
```

[Testcontainers 설정](src/test/java/com/parentingbystudy/backend/TestcontainersConfiguration.java)이 PostgreSQL 컨테이너를 시작하고 연결 정보를 제공합니다. 임시 DB의 데이터는 종료 후 유지되지 않을 수 있습니다. 서버를 중지하려면 실행한 터미널에서 `Ctrl+C`를 누릅니다.

### 4. 실행 확인

서버가 시작되면 **다른 PowerShell 창**에서 다음 명령을 실행합니다.

```powershell
(Invoke-RestMethod http://localhost:8080/actuator/health).status
```

`UP`이 표시되면 헬스 체크를 통과한 것입니다. 브라우저에서도 [서버 상태](http://localhost:8080/actuator/health)를 확인할 수 있습니다. 이 결과는 개별 게임 기능이나 AI 연동의 성공 여부까지 보장하지 않습니다.

## 개발 DB로 실행하기

기존 데이터를 유지하며 개발할 때는 pgvector를 지원하는 개발용 PostgreSQL과 사용할 데이터베이스를 먼저 준비합니다. 직접 설치한 PostgreSQL에 연결할 때는 Docker가 필요하지 않습니다.

| 환경 변수 | 의미 |
| --- | --- |
| `DB_HOST`, `DB_PORT` | PostgreSQL 호스트와 포트 |
| `DB_NAME` | 사용할 데이터베이스 이름 |
| `DB_USER`, `DB_PASSWORD` | 접속 계정과 비밀번호 |

위 다섯 변수는 `.env`나 `.env.example`에 추가하지 않습니다. 설정하지 않은 값에는 [로컬 프로필](src/main/resources/application-local.yaml)의 기본값이 적용됩니다.

- **IntelliJ IDEA**에서 `Run → Edit Configurations → BackendApplication → Modify options → Environment variables`에 값을 설정합니다. 작업 디렉터리를 백엔드 저장소 루트로 지정한 뒤 해당 실행 구성을 시작합니다.
- **PowerShell**에서는 같은 세션에 필요한 DB 환경 변수를 설정한 뒤 아래 명령을 실행합니다. IntelliJ 실행 구성의 값은 내장 터미널에도 자동으로 전달되지 않습니다.

```powershell
.\gradlew.bat bootRun
```

기본 포트는 `8080`입니다. 같은 포트에서 `bootTestRun`이 실행 중이라면 먼저 종료하세요.

## 환경 변수

[.env.example](.env.example)은 로컬 설정의 기준입니다. [공통 설정](src/main/resources/application.yaml)은 작업 디렉터리의 `.env`를 읽습니다. 실제 비밀값은 커밋하거나 로그에 공유하지 마세요.

| 변수 | 설정 방법 |
| --- | --- |
| `JWT_SECRET` | 필수. JWT 서명용 비밀값을 UTF-8 기준 32바이트 이상으로 설정합니다. |
| `JWT_ABSOLUTE_TIMEOUT` | JWT의 최대 유효 시간입니다. 기본값은 `30d`이며, 유휴 세션 제한은 별도로 24시간 적용됩니다. |
| `AI_BASE_URL` | 필수. 로컬 FastAPI 주소의 기본 예시는 `http://localhost:8000`입니다. |
| `AI_SERVICE_TOKEN` | 필수. AI 서버에 설정한 서비스 토큰과 같은 값을 사용합니다. |
| `CORS_ALLOWED_ORIGINS` | 허용할 화면 주소입니다. 기본값은 `http://localhost:5173`이며 여러 주소는 쉼표로 구분합니다. |
| `UPLOAD_DIR` | 업로드 파일 저장 경로입니다. 기본값은 `./uploads`입니다. |
| `DEV_ADMIN_EMAILS` | 디버그 기능용 계정 이메일 목록입니다. 여러 값은 쉼표로 구분합니다. |

기본 프로필은 `local`입니다. [운영 프로필](src/main/resources/application-prod.yaml)은 `SPRING_PROFILES_ACTIVE=prod`로 선택하며 DB와 서비스 설정을 배포 환경에서 주입합니다. 운영 프로필에서는 디버그 API가 비활성화됩니다.

## 테스트와 빌드

| 목적 | PowerShell | macOS / Linux |
| --- | --- | --- |
| 임시 DB로 실행 | `.\gradlew.bat bootTestRun` | `sh gradlew bootTestRun` |
| 기존 DB로 실행 | `.\gradlew.bat bootRun` | `sh gradlew bootRun` |
| 테스트 | `.\gradlew.bat test` | `sh gradlew test` |
| 테스트 포함 빌드 | `.\gradlew.bat build` | `sh gradlew build` |

현재 [애플리케이션 시작 테스트](src/test/java/com/parentingbystudy/backend/BackendApplicationTests.java)는 Testcontainers를 사용하므로 테스트와 전체 빌드에는 Docker가 필요합니다. 테스트 결과는 `build/reports/tests/test/index.html`, 빌드한 JAR은 `build/libs/`에서 확인합니다.

## 실행 문제 해결

| 증상 | 먼저 확인할 사항 |
| --- | --- |
| Docker 환경을 찾지 못함 | Docker를 시작하고 같은 터미널에서 `docker info`가 성공하는지 확인합니다. |
| DB 연결 거부 또는 인증 실패 | 활성 프로필, DB 실행 상태, 실행한 환경에 주입된 다섯 변수의 설정 여부를 확인합니다. |
| `.env` 변경이 반영되지 않음 | 작업 디렉터리와 파일 위치를 확인하고 서버를 다시 시작합니다. |
| 8080 포트 사용 중 | 다른 실행 구성이나 터미널에서 시작한 백엔드가 실행 중인지 확인합니다. |
| Flyway 또는 스키마 검증 실패 | 연결한 DB와 적용된 버전을 확인하고 [DB 변경 요청 절차](docs/database-convention.md#2-데이터베이스-변경-요청)를 따릅니다. |

## 개발 문서

| 찾는 내용 | 문서 |
| --- | --- |
| 작업 범위, 담당자 협의, AI 에이전트 지침 | [AGENTS.md](AGENTS.md) |
| 도메인별 파일 위치와 계층별 책임 | [패키지 구조](docs/package-structure.md) |
| 요청·응답, 접근 권한, 오류 및 멱등성 처리 | [API 작성 규칙](docs/api-convention.md) |
| 코드에 사용할 도메인 용어 | [도메인 용어 규칙](docs/domain-terminology.md) |
| DB 담당자, 스키마 변경 요청과 Flyway | [데이터베이스 관리 규칙](docs/database-convention.md) |
| 오류 공유 대상과 등록 승인 절차 | [에러 리포트](docs/error-report.md) |
| API별 브랜치명, 커밋, PR 작성과 리뷰 | [Git 컨벤션](docs/git-convention.md) |

기획과 기능별 명세는 Notion에서 **2팀 - 어쩌다 보니 공부로 육아 중 (PARENTING BY STUDY)** 페이지를 검색한 뒤 연결된 기획서, 기능 명세서, API 명세서, ERD 정의서를 확인하세요.
