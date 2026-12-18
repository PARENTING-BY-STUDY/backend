# PARENTING BY STUDY 백엔드 뼈대 연동 DB 설치 가이드

더미데이터 검토 수정본입니다. 기본 계정과 상황 선택 방법은 [더미데이터 상세 가이드](sql/DUMMY_DATA_GUIDE.md)를 먼저 확인하세요.

이 가이드는 C:/myWs/parenting_by_study/backend 에 있는 팀 프로젝트를 확인한 후 작성했습니다. 기존 프로젝트는 수정하지 않았으며, 별도 압축 파일의 내용을 검토한 뒤 필요한 파일을 프로젝트에 복사하는 방식입니다.

## 1. 확인된 프로젝트 설정

| 항목 | 현재 설정 |
|---|---|
| Java | 21 |
| Spring Boot | 4.1.3 |
| DB | PostgreSQL + pgvector (팀 Testcontainers 이미지 pg17) |
| 스키마 관리 | Flyway 활성화 |
| Flyway 폴더 | src/main/resources/db/migration (현재 .gitkeep만 존재) |
| Hibernate | ddl-auto: validate |
| 기본 프로필 | local |
| 기본 DB명 | parenting_by_study |
| DB 환경 변수 | DB_HOST, DB_PORT, DB_NAME, DB_USER, DB_PASSWORD |
| 수동 SQL 폴더 | sql (현재 .gitkeep만 존재) |

로컬 DB는 기존 초기화 스크립트와 일치하도록 parenting_by_study_dev를 사용하고 IntelliJ 실행 환경 변수 DB_NAME으로 기본값을 덮어씁니다. 공용 설정 파일을 편집할 필요가 없습니다.

팀 저장소에는 Flyway가 이미 설정되어 있습니다. V1~V3 마이그레이션을 Spring Boot가 자동 실행하고, 개발용 더미데이터는 sql 폴더에서 직접 실행합니다. Flyway는 각 마이그레이션을 트랜잭션으로 처리하므로 V1~V3 내의 기존 BEGIN/COMMIT은 제거했습니다.

참고 [Spring Boot DB 초기화](https://docs.spring.io/spring-boot/how-to/data-initialization.html) · [Flyway 트랜잭션 처리](https://documentation.red-gate.com/fd/schema-model-273973399.html)

## 2. 먼저 JDK와 Docker 준비

현재 시스템 java -version은 JDK 17이고 Docker Linux 엔진에 연결되지 않는 상태였습니다. 프로젝트의 Java 21 요구사항에 맞게 아래 순서로 준비하세요.

1. IntelliJ에서 C:/myWs/parenting_by_study/backend 를 엽니다.
2. File → Project Structure → Project → SDK에서 JDK 21을 선택합니다. 목록에 없다면 Download JDK로 JDK 21을 설치합니다.
3. Settings → Build, Execution, Deployment → Build Tools → Gradle → Gradle JVM도 JDK 21로 선택합니다.
4. Gradle 프로젝트를 동기화합니다.
5. Docker Desktop을 실행하고 IntelliJ Terminal에서 docker version으로 Client와 Server가 모두 표시되는지 확인합니다.

참고 [IntelliJ Gradle 설정](https://www.jetbrains.com/help/idea/gradle.html)

## 3. 파일 복사

Backend_Flyway_DB_71.zip의 압축을 풉니다.

현재 체크아웃은 main입니다. 팀에 공유할 작업을 한다면 팀 규칙대로 최신 origin/develop을 기반으로 작업 브랜치를 생성하세요. 새 마이그레이션은 팀 동료와 검토 후 병합합니다.

예시 (IntelliJ Terminal, backend 폴더)

```powershell
git fetch origin
git switch -c chore/db-initial-migration origin/develop
```

브랜치 생성 전에 미커밋 작업과 최신 마이그레이션 파일 유무를 확인하세요. 현재 확인한 origin/develop은 마이그레이션 파일이 비어 있는 상태입니다.

아래 경로로 압축을 푼 파일을 복사합니다. 기존 src와 sql 폴더는 병합하고 원래 소스 파일은 유지합니다.

```text
backend/
├── compose.local.yaml
├── sql/
│   ├── 00_create_database.sql
│   ├── 04_seed_master.sql
│   ├── 05_seed_mvp.sql
│   ├── 06_seed_advanced.sql
│   ├── 07_seed_endings_mvp.sql
│   ├── 07_seed_endings_advanced.sql
│   ├── 08_verify.sql
│   ├── 09_seed_boundaries.sql
│   ├── reset_mvp.sql
│   ├── reset_all.sql
│   ├── reset_mvp_parallel.sql
│   ├── reset_all_parallel.sql
│   ├── DUMMY_DATA_GUIDE.md
│   ├── ERD_API_대조.md
│   └── fixtures/
└── src/main/resources/db/migration/
    ├── V1__init_schema.sql
    ├── V2__add_constraints.sql
    └── V3__add_indexes.sql
```

기존 migration 폴더와 sql 폴더의 .gitkeep은 실제 파일 복사 후 팀 관례에 따라 제거할 수 있습니다. 더미데이터 SQL을 Flyway 마이그레이션 폴더에 넣으면 서버 기동 시 개발 데이터가 들어갈 수 있으므로 sql 폴더에 둡니다.

## 4. PostgreSQL 17 서버 실행

팀의 Testcontainers와 동일한 pgvector/pgvector:pg17 이미지를 사용합니다. 로컬 PostgreSQL 서버가 이미 실행 중이라면 기존 pgvector를 설치한 PostgreSQL 연결을 사용할 수 있습니다.

Docker Desktop의 엔진이 실행된 상태에서 backend 루트의 IntelliJ Terminal로 다음 명령을 실행합니다.

```powershell
docker compose -f compose.local.yaml up -d
docker compose -f compose.local.yaml ps
```

로컬 예시 계정은 postgres/postgres이며 부모 프로젝트의 기본 개발 설정과 같습니다. 비밀번호를 변경하려면 컨테이너 최초 실행 전에 다음처럼 터미널 환경 변수에 설정합니다.

```powershell
$env:POSTGRES_PASSWORD = "본인의_로컬_비밀번호"
docker compose -f compose.local.yaml up -d
```

기존 데이터 볼륨이 있으면 환경 변수로 지정한 비밀번호가 자동으로 기존 계정 비밀번호를 변경하지 않습니다. 5432 포트가 이미 사용 중이면 compose.local.yaml의 호스트 쪽 포트를 5433 등으로 수정하고 이후 연결 설정과 DB_PORT도 동일하게 변경합니다.

## 5. IntelliJ에서 프로젝트 DB 생성

1. View → Tool Windows → Database를 엽니다.
2. + → Data Source → PostgreSQL을 선택합니다.
3. Host=localhost, Port=5432, Database=postgres, User=postgres, Password=로컬 비밀번호를 입력합니다.
4. 드라이버 다운로드 요구가 표시되면 설치하고 Test Connection을 실행합니다.
5. postgres 데이터 소스의 콘솔을 엽니다(F4). backend/sql/00_create_database.sql의 조회문으로 parenting_by_study_dev 존재 여부를 확인합니다.
6. 없다면 Auto-commit 모드에서 아래 명령을 각각 실행합니다.

```sql
CREATE DATABASE parenting_by_study_dev ENCODING 'UTF8';
ALTER DATABASE parenting_by_study_dev SET timezone TO 'Asia/Seoul';
```

7. Database 창에 새 PostgreSQL 데이터 소스를 추가합니다. Database만 parenting_by_study_dev로 바꾸고 Test Connection을 확인합니다.

```sql
SELECT current_database(), current_schema();
```

결과는 parenting_by_study_dev, public이어야 합니다. Flyway가 빈 개발 DB에 테이블을 생성하므로 여기서는 CREATE TABLE을 직접 실행하지 않습니다.

## 6. Spring Boot 환경 변수와 실행

1. backend 루트의 팀 .env.example을 .env로 복사하고 JWT_SECRET(32자 이상), AI_SERVICE_TOKEN 등 필요한 로컬 값을 설정합니다. 실연동 시 AI 서버와 토큰을 동일하게 사용합니다. .env를 Git에 올리지 않습니다.
2. IntelliJ Run → Edit Configurations에서 BackendApplication 실행 구성을 선택합니다.
3. Modify options → Environment variables를 열고 다음 값을 등록합니다.

| 환경 변수 | 값 |
|---|---|
| DB_HOST | localhost |
| DB_PORT | 5432 |
| DB_NAME | parenting_by_study_dev |
| DB_USER | postgres |
| DB_PASSWORD | 로컬 비밀번호 |
| SPRING_PROFILES_ACTIVE | local (기본값이 local이므로 생략 가능) |

4. application.yaml의 flyway.enabled=true와 ddl-auto=validate 설정을 사용합니다.
5. BackendApplication.java의 main 옆 실행 버튼으로 실행합니다.

정상 연결 시 Flyway가 V1 → V2 → V3 순서로 적용됩니다. BackendApplication은 실제 로컬 DB를 사용합니다. TestBackendApplication의 bootTestRun은 Testcontainers에서 별도 임시 DB를 실행하는 진입점입니다.

서버는 http://localhost:8080/actuator/health 에서 연결 상태를 확인할 수 있습니다.

IntelliJ 실행 구성의 환경 변수는 Terminal의 별도 Gradle 명령에 자동 적용되지 않습니다. Terminal에서 bootRun을 실행하는 경우 같은 DB 환경 변수를 터미널 세션에 별도로 지정해야 합니다.

## 7. 테이블 생성 여부 확인

IntelliJ Database 창에서 parenting_by_study_dev를 새로고침하고 아래 SQL을 실행합니다.

```sql
SELECT installed_rank, version, description, success
FROM public.flyway_schema_history
ORDER BY installed_rank;

SELECT COUNT(*) AS game_tables
FROM information_schema.tables
WHERE table_schema = 'public'
  AND table_type = 'BASE TABLE'
  AND LEFT(table_name, 4) = 'tbl_';

SELECT COUNT(*) AS game_columns
FROM information_schema.columns
WHERE table_schema = 'public'
  AND LEFT(table_name, 4) = 'tbl_';
```

기대 결과는 V1, V2, V3 모두 success=true, 게임 테이블 71개, 컬럼 398개입니다. Flyway가 자동으로 만드는 flyway_schema_history는 마이그레이션 관리용 시스템 테이블이며 ERD의 게임 테이블 수에는 포함되지 않습니다.

## 8. 더미데이터 삽입

개발 서버를 정지하고 IntelliJ Database 창에서 parenting_by_study_dev 데이터 소스를 우클릭합니다. SQL Scripts → Run SQL Script를 선택하여 다음 중 필요한 범위의 파일을 실행합니다.

| 목표 | 실행 파일 | 예상 회원 수 |
|---|---|---:|
| MVP 대표 상황 | sql/reset_mvp.sql | 6 |
| MVP·고도화 대표 상황 | sql/reset_all.sql | 9 |
| MVP 병렬 테스트 | sql/reset_mvp_parallel.sql | 20 |
| MVP·고도화 병렬 테스트 | sql/reset_all_parallel.sql | 35 |
| 추가 경계값 검증 필요 | 전체 모드 실행 후 sql/09_seed_boundaries.sql | 39 또는 65 |

초기화 스크립트는 parenting_by_study_dev에 있는 71개 게임 테이블을 비우고 다시 채웁니다. Flyway 이력은 유지됩니다. 개별 시드 파일을 이미 실행한 후에 reset 파일을 실행해도 같은 테스트 결과가 복원됩니다. 기존 데이터가 있으면 모두 삭제되므로 전용 로컬 개발 DB에만 실행합니다.

기본 계정의 테스트 상황을 변경하려면 초기화 파일 상단의 `SET LOCAL dev_seed.members` 숫자 목록을 수정하세요. 각 번호와 계정에 대한 설명은 [더미데이터 상세 가이드](sql/DUMMY_DATA_GUIDE.md)에 있습니다. 기존 04~07 시드 SQL은 구성 검토용 원본으로 두고, 실제 삽입은 선택한 reset 파일 하나를 실행합니다. 08_verify는 마지막에 실행합니다.

일반 테스트 이메일 회원 비밀번호는 Usertest!123 입니다. 관리자 이메일은 admin@example.test, 전용 테스트 비밀번호는 Admintest!123이며 `.env`의 DEV_ADMIN_EMAILS에 이메일을 지정합니다. 실제 권한 검증 및 JWT 발급은 백엔드 구현이 필요합니다. 회원 식별자가 필요한 API는 tbl_member.member_id를, 딸 식별자가 필요한 API는 tbl_daughter.daughter_id를 확인해 실제 API 규약에 맞춰 테스트하세요.

## 9. 더미데이터 검증

sql/08_verify.sql을 parenting_by_study_dev에서 실행합니다.

```sql
SELECT current_database();
SELECT COUNT(*) FROM tbl_member;
SELECT COUNT(*) FROM tbl_ending_catalog;
SELECT COUNT(*) FROM tbl_festival_opponent;
SELECT * FROM tbl_member ORDER BY member_id;
```

MVP 또는 전체 모드의 예상 회원 수에 맞고 엔딩 기본 목록 10종 및 상대 후보 7명이 조회되어야 합니다. 더미데이터 초기화 후에도 flyway_schema_history의 V1~V3는 그대로 유지돼야 합니다.

보완 정보는 sql/ERD_API_대조.md의 저장 형식 규약에 설명되어 있습니다. 데이터 파일은 SQL 내부 원문 근거와 일치하지만 실제 1536차원 임베딩 생성, RAG 검색, Neo4j 개념 연결과 OAuth·결제 연동은 구현 이후 앱을 통해 검증해야 합니다.

## 10. 이후 팀 개발 시 주의할 점

- 적용한 마이그레이션 SQL은 내용을 고치지 않고, 추후 합의된 변경사항은 V4 등 새 버전으로 추가합니다.
- Flyway가 관리할 DB에 이전 01_schema.sql/02_constraints.sql/03_indexes.sql을 수동 생성했다면 Flyway 초기화가 충돌할 수 있습니다. 기존 데이터는 유지하고 별도의 빈 개발 DB에 V1~V3를 최초 적용하세요. 설정 변경으로 이력 검증을 생략하는 방식은 피합니다.
- 더미데이터를 다시 만들 때는 reset_mvp 또는 reset_all만 실행합니다. 반복할 때 스키마를 수동으로 만들 필요가 없습니다.
- 프로젝트 코드 및 기존 설정 파일은 수정하지 않았습니다. 변환한 V1~V3의 SQL은 PostgreSQL 기반 격리 엔진에서 Flyway 방식의 별도 트랜잭션으로 실행 검증했습니다. 71개 테이블·398개 컬럼과 타입이 ERD와 일치하고, 6/9/20/35개 회원 모드의 재삽입 시 마이그레이션 이력이 보존됐습니다. 실제 Spring Boot + Docker PostgreSQL 17 기동은 JDK 21 및 Docker 엔진이 준비된 뒤 확인해야 합니다.
