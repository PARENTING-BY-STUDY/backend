-- ============================================================
-- PARENTING BY STUDY
-- 00_setup_extensions.sql
-- 프로젝트 개발용 PostgreSQL 확장 기능 설정
--
-- 실행 계정 : postgres (관리자)
-- 대상 DB   : parenting_by_study
-- DB 소유자 : pbs_team (프로젝트 전용 계정)
-- 실행 목적 : vector 확장 기능 설치 및 검증
-- 실행 환경 : IntelliJ Database Console 또는 psql
--
-- 사전 조건
-- 1. PostgreSQL 17 + pgvector 컨테이너 실행
-- 2. pbs_team 프로젝트 전용 계정 생성
-- 3. parenting_by_study 데이터베이스 생성
-- 4. 데이터베이스 소유자가 pbs_team인지 확인
--
-- 확장 기능 설치 정책
-- 1. vector     : postgres 관리자 계정으로 사전 설치
-- 2. btree_gist : Flyway V1 마이그레이션에서 설치
-- 3. pgcrypto   : Flyway V1 마이그레이션에서 설치
--
-- 주의 사항
-- 1. 반드시 프로젝트 데이터베이스에 접속한 후 실행합니다.
-- 2. 기존 확장 기능이나 데이터를 삭제하지 않습니다.
-- 3. 최초 환경 구축 시 Spring Boot 실행 전에 수행합니다.
-- ============================================================


-- ============================================================
-- 1. 현재 접속 정보 확인
-- ============================================================

SELECT
    current_database() AS database_name,
    current_user AS current_account,
    current_schema() AS schema_name;


-- ============================================================
-- 2. 실행 환경 검증 및 vector 확장 기능 설치
-- ============================================================

DO $$
BEGIN
    -- 프로젝트 데이터베이스 확인
    IF current_database() <> 'parenting_by_study' THEN
        RAISE EXCEPTION
            'parenting_by_study DB에서만 실행할 수 있습니다. 현재 DB: %',
            current_database();
    END IF;

    -- 관리자 계정 확인
    IF current_user <> 'postgres' THEN
        RAISE EXCEPTION
            'postgres 관리자 계정으로 실행해야 합니다. 현재 계정: %',
            current_user;
    END IF;

    -- 프로젝트 데이터베이스 소유자 확인
    IF NOT EXISTS (
        SELECT 1
        FROM pg_database
        WHERE datname = current_database()
          AND pg_get_userbyid(datdba) = 'pbs_team'
    ) THEN
        RAISE EXCEPTION
            '프로젝트 데이터베이스 소유자가 pbs_team이 아닙니다.';
    END IF;

    -- vector 확장 기능 설치 가능 여부 확인
    IF NOT EXISTS (
        SELECT 1
        FROM pg_available_extensions
        WHERE name = 'vector'
    ) THEN
        RAISE EXCEPTION
            'vector 확장 기능을 사용할 수 없습니다. Docker 이미지를 확인하세요.';
    END IF;

    -- 기존 vector 확장 기능의 설치 스키마 확인
    IF EXISTS (
        SELECT 1
        FROM pg_extension e
        JOIN pg_namespace n
            ON e.extnamespace = n.oid
        WHERE e.extname = 'vector'
          AND n.nspname <> 'public'
    ) THEN
        RAISE EXCEPTION
            'vector 확장 기능이 public 이외의 스키마에 설치되어 있습니다.';
    END IF;

    -- vector 확장 기능 설치
    IF NOT EXISTS (
        SELECT 1
        FROM pg_extension
        WHERE extname = 'vector'
    ) THEN
        CREATE EXTENSION vector WITH SCHEMA public;

        RAISE NOTICE 'vector 확장 기능 설치 완료';
    ELSE
        RAISE NOTICE 'vector 확장 기능이 이미 설치되어 있습니다.';
    END IF;
END;
$$;


-- ============================================================
-- 3. 확장 기능 설치 결과 및 소유권 확인
-- ============================================================

-- vector 확장 기능이 public 스키마에 설치되었는지 확인합니다.
-- vector 확장 기능의 소유자가 postgres인지 확인합니다.

SELECT
    e.extname AS extension_name,
    e.extversion AS extension_version,
    n.nspname AS schema_name,
    pg_get_userbyid(e.extowner) AS owner_name
FROM pg_extension e
JOIN pg_namespace n
    ON e.extnamespace = n.oid
ORDER BY e.extname;


-- ============================================================
-- 4. 프로젝트 필수 확장 기능 설치 상태 확인
-- ============================================================

-- Flyway 최초 실행 전에는 vector만 설치된 상태가 정상입니다.
-- Flyway V1 실행 후에는 세 가지 확장 기능이 모두 설치되어야 합니다.

SELECT
    e.name AS extension_name,
    e.default_version,
    e.installed_version,
    CASE
        WHEN e.installed_version IS NOT NULL THEN '설치 완료'
        WHEN e.name = 'vector' THEN '관리자 설치 필요'
        ELSE 'Flyway 설치 예정'
    END AS installation_status
FROM pg_available_extensions e
WHERE e.name IN ('vector', 'btree_gist', 'pgcrypto')
ORDER BY e.name;