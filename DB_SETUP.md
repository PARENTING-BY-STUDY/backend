# PARENTING BY STUDY 개발 DB 설치 가이드

팀원은 각자의 PC에서 독립적인 PostgreSQL 컨테이너를 사용합니다. 공통 개발 DB는 `parenting_by_study`, 프로젝트 계정은 `pbs_team`이며 초기화 후 일반 사용자 8명과 게임 관리자 1명으로 구성됩니다.

## 1. 개발 환경 준비

| 항목 | 설정 |
|---|---|
| Java | 21 |
| Spring Boot | 4.1.3 |
| PostgreSQL | pgvector/pgvector:pg17 |
| 스키마 | Flyway V1~V4, 게임 테이블 71개, 컬럼 400개 |
| DB 접속 | localhost:5432 |
| DB 이름 | parenting_by_study |
| DB 소유자 및 프로젝트 접속 계정 | pbs_team |
| 기본 스키마 및 시간대 | public, Asia/Seoul |

최신 팀 프로젝트를 내려받은 후 IntelliJ에서 backend 폴더를 엽니다. Project Structure에서 JDK 21과 언어 수준 21을 지정하고, Settings → Build Tools → Gradle에서 Gradle JVM을 JDK 21로 지정한 뒤 동기화합니다.

Docker Desktop을 실행하고 Terminal에서 `docker version`과 `docker compose version`을 확인합니다.

## 2. SQL 파일 구성

| 파일 | 역할 |
|---|---|
| `sql/00_create_database.sql` | 관리자 계정으로 프로젝트 역할·DB 생성 |
| `sql/00_setup_extensions.sql` | 관리자 계정으로 vector 사전 설치 |
| `sql/00_setup_local.sql` | 개인 로컬 DB 초기화 허용 표시 등록 |
| `src/main/resources/db/migration/V1~V4` | Flyway가 스키마·제약조건·인덱스 적용 |
| `sql/reset_all.sql` | 9개 테스트 계정 및 더미데이터 초기화 |
| `sql/08_verify.sql` | 더미데이터 검증 |

## 3. PostgreSQL 서버 실행

Docker Desktop에서 Linux 엔진이 실행되면 backend 폴더의 PowerShell Terminal에서 최초 초기화에 사용할 관리자 비밀번호를 입력합니다.

```powershell
$dbAdminPassword = Read-Host "PostgreSQL 관리자 비밀번호" -AsSecureString
$env:POSTGRES_PASSWORD = [System.Net.NetworkCredential]::new("", $dbAdminPassword).Password
docker --context desktop-linux compose -f compose.local.yaml up -d postgres
docker --context desktop-linux compose -f compose.local.yaml ps
```

비밀번호는 팀에서 정한 로컬 개발용 값을 사용하고 Git에 기록하지 않습니다. 기존 볼륨이 있다면 환경 변수 입력으로 기존 관리자 비밀번호가 바뀌지 않습니다. 기존 데이터를 보존해야 하는 경우 먼저 백업하고 볼륨을 삭제하지 않습니다. 기본 포트는 로컬 PC의 5432로 제한되어 있습니다.

## 4. 프로젝트 계정 및 DB 생성

1. IntelliJ Database 창에 PostgreSQL 데이터 소스를 추가합니다.
2. Host는 localhost, Port는 5432, User와 Database는 모두 postgres로 설정하고 관리자 비밀번호를 입력합니다.
3. Test Connection 성공 후 관리자 콘솔에서 `sql/00_create_database.sql`의 각 번호에 해당하는 SQL을 순서대로 개별 실행합니다. 파일 내 비밀번호 설정 안내를 따라 신규 계정에 비밀번호를 지정합니다.
4. 기존 계정과 DB가 있으면 조회 결과와 권한·소유자를 확인하고 해당 생성 단계는 건너뜁니다. 이미 다른 소유자가 있거나 보존할 기존 데이터가 있으면 백업 및 이전 범위를 검토합니다.
5. CREATE DATABASE는 Auto-commit 상태에서 단독 실행합니다. 최종 DB 이름은 `parenting_by_study`, 소유자는 `pbs_team`, 인코딩은 UTF8, 시간대는 Asia/Seoul입니다.

프로젝트 계정의 비밀번호는 관리자 콘솔에서 직접 설정하며 SQL 파일에 기록하지 않습니다.

```powershell
docker --context desktop-linux compose -f compose.local.yaml exec postgres psql -U postgres -d postgres
```

psql에서 `\password pbs_team`을 실행하여 팀 프로젝트용 비밀번호를 입력하고 `\q`로 종료합니다.

## 5. 확장 기능 및 로컬 환경 설정

backend 폴더의 IntelliJ Terminal에서 다음 명령을 순서대로 실행합니다.

```powershell
docker --context desktop-linux compose -f compose.local.yaml cp ./sql/00_setup_extensions.sql postgres:/tmp/00_setup_extensions.sql
docker --context desktop-linux compose -f compose.local.yaml exec -T postgres psql -X -v ON_ERROR_STOP=1 -U postgres -d parenting_by_study -f /tmp/00_setup_extensions.sql
docker --context desktop-linux compose -f compose.local.yaml cp ./sql/00_setup_local.sql postgres:/tmp/00_setup_local.sql
docker --context desktop-linux compose -f compose.local.yaml exec -T postgres psql -X -v ON_ERROR_STOP=1 -U postgres -d parenting_by_study -f /tmp/00_setup_local.sql
```

vector는 관리자 계정이 설치하며 btree_gist와 pgcrypto는 Flyway가 자동 설치합니다. 환경 설정 SQL은 개인 PC의 Docker PostgreSQL에서만 실행합니다.

IntelliJ에 프로젝트 데이터 소스를 별도로 추가합니다. Host는 localhost, Port는 5432, User는 pbs_team, Database는 parenting_by_study, Password는 프로젝트용 비밀번호입니다. Options의 Time zone을 Asia/Seoul로 지정하고 재접속합니다.

```sql
SELECT current_database(), current_user, current_setting('TimeZone'),
       current_setting('pbs.environment', true);
```

기대 결과는 parenting_by_study, pbs_team, Asia/Seoul, local입니다.

## 6. Spring Boot 환경 변수와 실행

backend 루트에서 `.env.example`을 `.env`로 복사합니다. JWT_SECRET은 UTF-8 기준 32바이트 이상의 비밀값을 설정합니다. AI 연동 시 AI 서비스 토큰을 양쪽 서버에서 동일하게 사용합니다. 개발자 테스트 계정을 사용하려면 DEV_ADMIN_EMAILS에 admin@example.test를 설정합니다. `.env` 파일은 Git에 올리지 않습니다.

IntelliJ에서 Run → Edit Configurations → BackendApplication을 선택하거나 새 Spring Boot 실행 구성을 만듭니다. Java 21을 사용하고 main class는 com.parentingbystudy.backend.BackendApplication, Active profiles는 local입니다. 환경 변수에 다음 값을 입력합니다.

| 환경 변수 | 값 |
|---|---|
| DB_HOST | localhost |
| DB_PORT | 5432 |
| DB_NAME | parenting_by_study |
| DB_USER | pbs_team |
| DB_PASSWORD | 프로젝트용 비밀번호 |

DB 환경 변수는 IntelliJ 실행 설정이나 Terminal 세션으로 전달합니다. IntelliJ 환경 변수는 별도의 Terminal에 자동 전달되지 않습니다.

서버를 실행하면 Flyway V1~V4가 테이블, 제약조건 및 인덱스를 생성합니다. Hibernate는 스키마를 검증합니다. 서버 상태는 http://localhost:8080/actuator/health 에서 확인합니다. TestBackendApplication의 bootTestRun은 Testcontainers를 사용하는 별도 진입점입니다.

## 7. 스키마 검증

프로젝트 데이터 소스를 새로고침하고 다음 SQL을 실행합니다.

```sql
SELECT version, description, installed_by, success
FROM public.flyway_schema_history
ORDER BY installed_rank;

SELECT tableowner, COUNT(*) AS game_tables
FROM pg_tables
WHERE schemaname = 'public' AND LEFT(tablename, 4) = 'tbl_'
GROUP BY tableowner;

SELECT COUNT(*) AS game_columns
FROM information_schema.columns
WHERE table_schema = 'public' AND LEFT(table_name, 4) = 'tbl_';

SELECT extname, extversion, pg_get_userbyid(extowner) AS owner_name
FROM pg_extension
WHERE extname IN ('vector', 'btree_gist', 'pgcrypto')
ORDER BY extname;
```

신규 DB의 기대 결과는 V1~V4 성공 및 실행 계정 pbs_team, pbs_team 소유 게임 테이블 71개, 컬럼 400개입니다. vector 소유자는 postgres이고 btree_gist 및 pgcrypto 소유자는 pbs_team입니다. Flyway 이력 테이블은 게임 테이블 개수에서 제외합니다.

## 8. 더미데이터 삽입 및 초기화

1. Spring Boot 서버를 정지합니다.
2. IntelliJ Database 창에서 개인 로컬 `pbs_team@localhost` 데이터 소스를 선택합니다.
3. SQL Scripts → Run SQL Script를 선택하고 `sql/reset_all.sql` 파일 전체를 한 번에 실행합니다. Auto-commit 상태의 동일한 세션에서 파일에 포함된 BEGIN부터 COMMIT까지 실행합니다. 오류가 발생하면 실행을 중단하고 결과를 확인합니다.
4. 새 테스트 상태가 필요하면 [더미데이터 상세 가이드](sql/DUMMY_DATA_GUIDE.md)를 참고하여 파일 상단의 `SET LOCAL dev_seed.members` 상황 번호를 선택한 후 같은 파일을 실행합니다.

초기화는 로컬 개발 환경으로 등록된 DB와 프로젝트 계정을 검사하고 기존 게임 데이터를 지운 뒤 9개 계정으로 구성합니다. 스키마와 Flyway 이력은 보존합니다. 공유 DB·운영 DB에서는 사용하지 않습니다. 테스트 데이터 SQL을 Flyway 마이그레이션 폴더에 넣지 않습니다.

기본 사용자 이메일은 user1@example.test부터 user8@example.test까지이고 관리자 이메일은 admin@example.test입니다. 사용자별 상황과 테스트 로그인 암호는 [더미데이터 상세 가이드](sql/DUMMY_DATA_GUIDE.md)를 참고합니다. 30명 랭킹 정원 및 플래시카드 50장 등 기본 데이터로 직접 확인할 수 없는 경계값은 별도 격리 테스트 환경에서 검증합니다.

## 9. 더미데이터 검증

`sql/08_verify.sql`을 프로젝트 DB에서 실행한 후 다음 SQL을 조회합니다.

```sql
SELECT COUNT(*) AS member_count FROM public.tbl_member;
SELECT member_id, email, nickname FROM public.tbl_member ORDER BY member_id;
SELECT COUNT(*) AS ending_count FROM public.tbl_ending_catalog;
SELECT COUNT(*) AS opponent_count FROM public.tbl_festival_opponent;
```

기본 상황 선택값의 기대 결과는 회원 9명, 엔딩 10종, 상대 후보 7명입니다. 초기화 후에도 Flyway V1~V4 이력이 보존되어야 합니다. 자세한 행 수 기준은 [테이블별 데이터 검증표](sql/테이블별_데이터_검증표.md)를 참고합니다.

## 10. 팀 개발 시 주의할 점

- 적용된 Flyway 마이그레이션은 유지하고 새로운 스키마 변경은 팀 검토 후 새 버전으로 작성합니다.
- 각 PC의 DB 및 Docker 볼륨은 독립적으로 유지합니다. Git은 SQL과 문서를 공유하며 실제 DB에 저장된 데이터는 각 PC에 남습니다.
- 이전 PC에서 SQL로 재현할 수 없는 데이터는 백업 후 필요한 내용을 비교·복원합니다. 기존 DB는 검증 전에 삭제하지 않습니다.
- Neo4j, 실제 업로드 원본, 외부 API 및 운영 환경은 별도 연동 범위입니다.
