-- ============================================================
-- PARENTING BY STUDY
-- 00_create_database.sql
-- 프로젝트 개발용 계정 및 데이터베이스 생성
--
-- 실행 계정 : postgres
-- 접속 DB   : postgres
-- 실행 환경 : IntelliJ Database Console (Auto-commit)
--
-- 사전 조건
-- 1. Docker Desktop 실행
-- 2. PostgreSQL 17 + pgvector 컨테이너 실행
-- 3. postgres 관리자 계정 접속
--
-- 실행 방법
-- 1. 각 번호의 SQL을 순서대로 선택하여 개별 실행합니다.
-- 2. 기존 계정과 데이터베이스는 삭제하지 않습니다.
-- 3. CREATE DATABASE는 반드시 단독으로 실행합니다.
-- 4. 비밀번호는 SQL 파일에 직접 작성하지 않습니다.
--
-- 주의 사항
-- 최초 로컬 개발 환경 구축용 SQL입니다.
-- 파일 전체를 한 번에 실행하지 않습니다.
-- ============================================================


-- ============================================================
-- 1. 프로젝트 전용 계정 생성
-- ============================================================

-- pbs_team 계정이 존재하지 않는 경우에만 생성합니다.
-- 기존 계정의 비밀번호와 권한은 변경하지 않습니다.

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_roles
        WHERE rolname = 'pbs_team'
    ) THEN

        CREATE ROLE pbs_team WITH
            LOGIN
            NOSUPERUSER
            NOCREATEDB
            NOCREATEROLE
            INHERIT
            NOREPLICATION
            NOBYPASSRLS;

        RAISE NOTICE 'pbs_team 계정 생성 완료';

    ELSE

        RAISE NOTICE 'pbs_team 계정이 이미 존재합니다.';

    END IF;
END;
$$;


-- ============================================================
-- 2. 프로젝트 전용 계정 및 권한 확인
-- ============================================================

-- LOGIN, INHERIT는 true인지 확인합니다.
-- 나머지 관리자 관련 권한은 false인지 확인합니다.

SELECT
    rolname AS role_name,
    rolsuper AS superuser,
    rolcreatedb AS create_database,
    rolcreaterole AS create_role,
    rolcanlogin AS login,
    rolinherit AS inherit,
    rolreplication AS replication,
    rolbypassrls AS bypass_rls
FROM pg_roles
WHERE rolname = 'pbs_team';


-- ============================================================
-- 3. 프로젝트 전용 계정 비밀번호 설정
-- ============================================================

-- 신규 계정 생성 시 IntelliJ Terminal에서 별도로 진행합니다.
-- 기존 계정의 비밀번호가 설정되어 있다면 생략합니다.
--
-- 1. backend 폴더에서 PostgreSQL 관리자 콘솔 접속
-- docker compose -f compose.local.yaml exec postgres psql -U postgres -d postgres
--
-- 2. 프로젝트 전용 계정 비밀번호 설정
-- \password pbs_team
--
-- 3. PostgreSQL 콘솔 종료
-- \q
--
-- 실제 비밀번호를 SQL 파일이나 Git에 기록하지 않습니다.


-- 프로젝트 전용 계정 비밀번호 설정 여부 확인
-- password_configured가 true인지 확인합니다.

SELECT
    rolname AS role_name,
    rolpassword IS NOT NULL AS password_configured
FROM pg_authid
WHERE rolname = 'pbs_team';


-- ============================================================
-- 4. 기존 프로젝트 데이터베이스 확인
-- ============================================================

-- 조회 결과가 없으면 5번을 실행합니다.
-- 기존 DB가 존재하면 소유자와 인코딩을 확인합니다.
-- 소유자가 pbs_team이 아니면 작업을 중단하고 확인합니다.

SELECT
    datname AS database_name,
    pg_get_userbyid(datdba) AS owner_name,
    pg_encoding_to_char(encoding) AS encoding
FROM pg_database
WHERE datname = 'parenting_by_study';


-- ============================================================
-- 5. 프로젝트 데이터베이스 생성
-- ============================================================

-- 데이터베이스가 존재하지 않는 경우에만 실행합니다.
-- 기존 데이터베이스가 존재하면 이 단계를 건너뜁니다.
-- Auto-commit 상태에서 아래 문장만 단독으로 실행합니다.

CREATE DATABASE parenting_by_study
    WITH
    OWNER = pbs_team
    ENCODING = 'UTF8'
    TEMPLATE = template0;


-- ============================================================
-- 6. 프로젝트 데이터베이스 시간대 설정
-- ============================================================

ALTER DATABASE parenting_by_study
    SET timezone TO 'Asia/Seoul';


-- ============================================================
-- 7. 데이터베이스 생성 및 설정 결과 확인
-- ============================================================

-- Database : parenting_by_study
-- Owner    : pbs_team
-- Encoding : UTF8
-- Timezone : Asia/Seoul

SELECT
    d.datname AS database_name,
    pg_get_userbyid(d.datdba) AS owner_name,
    pg_encoding_to_char(d.encoding) AS encoding,
    s.setconfig AS database_settings
FROM pg_database d
LEFT JOIN pg_db_role_setting s
    ON d.oid = s.setdatabase
    AND s.setrole = 0
WHERE d.datname = 'parenting_by_study';