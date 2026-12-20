-- ============================================================
-- PARENTING BY STUDY
-- 00_setup_local.sql
-- 개인 로컬 개발 데이터베이스 환경 설정
--
-- 실행 계정 : postgres (관리자)
-- 대상 DB   : parenting_by_study
-- DB 소유자 : pbs_team (프로젝트 전용 계정)
-- 실행 목적 : 로컬 개발 환경 설정
-- 실행 환경 : 개인 PC의 Docker PostgreSQL
--
-- 목적
-- 1. 로컬 개발 데이터베이스 식별
-- 2. 더미데이터 초기화 SQL의 실행 환경 검증
--
-- 주의 사항
-- 1. 개인 로컬 개발 데이터베이스에서만 실행합니다.
-- 2. 공유 DB, 통합 테스트 DB, 운영 DB에서 실행하지 않습니다.
-- 3. 기존 환경 설정이 local 이외의 값이면 변경하지 않습니다.
-- 4. 설정 적용 후 데이터베이스에 다시 접속합니다.
-- ============================================================


-- ============================================================
-- 1. 현재 접속 환경 확인
-- ============================================================

SELECT
    current_database() AS database_name,
    current_user AS current_account,
    pg_get_userbyid(d.datdba) AS database_owner,
    current_setting('pbs.environment', true) AS environment
FROM pg_database d
WHERE d.datname = current_database();


-- ============================================================
-- 2. 실행 환경 검증 및 로컬 개발 환경 등록
-- ============================================================

DO $$
DECLARE
    existing_environment TEXT;
BEGIN
    -- 프로젝트 데이터베이스 확인
    IF current_database() <> 'parenting_by_study' THEN
        RAISE EXCEPTION
            'parenting_by_study DB에서만 실행할 수 있습니다. 현재 DB: %',
            current_database();
    END IF;

    -- 관리자 실행 계정 확인
    IF current_user <> 'postgres' THEN
        RAISE EXCEPTION
            'postgres 관리자 계정으로 실행해야 합니다. 현재 계정: %',
            current_user;
    END IF;

    -- 로컬 소켓 접속 여부 확인
    IF inet_client_addr() IS NOT NULL THEN
        RAISE EXCEPTION
            '로컬 Docker 컨테이너 내부의 psql에서 실행해야 합니다.';
    END IF;

    -- 데이터베이스 소유자 확인
    IF NOT EXISTS (
        SELECT 1
        FROM pg_database
        WHERE datname = current_database()
          AND pg_get_userbyid(datdba) = 'pbs_team'
    ) THEN
        RAISE EXCEPTION
            '프로젝트 데이터베이스 소유자가 pbs_team이 아닙니다.';
    END IF;

    -- 기존 데이터베이스 환경 설정 확인
    SELECT split_part(config_value, '=', 2)
    INTO existing_environment
    FROM pg_db_role_setting s
    CROSS JOIN LATERAL unnest(s.setconfig) AS config_value
    WHERE s.setdatabase = (
        SELECT oid
        FROM pg_database
        WHERE datname = current_database()
    )
        AND s.setrole = 0
        AND config_value LIKE 'pbs.environment=%';

    -- 기존 환경 설정 보호
    IF existing_environment IS NOT NULL
       AND existing_environment <> 'local' THEN
        RAISE EXCEPTION
            '기존 환경 설정을 변경할 수 없습니다. 현재 환경: %',
            existing_environment;
    END IF;

    -- 로컬 개발 환경 등록
    IF existing_environment IS NULL THEN
        ALTER DATABASE parenting_by_study
            SET pbs.environment TO 'local';

        RAISE NOTICE '로컬 개발 환경 설정 완료';
    ELSE
        RAISE NOTICE '이미 로컬 개발 환경으로 설정되어 있습니다.';
    END IF;
END;
$$;


-- ============================================================
-- 3. 데이터베이스 환경 설정 결과 확인
-- ============================================================

SELECT
    d.datname AS database_name,
    pg_get_userbyid(d.datdba) AS owner_name,
    s.setconfig AS database_settings
FROM pg_database d
LEFT JOIN pg_db_role_setting s
    ON d.oid = s.setdatabase
    AND s.setrole = 0
WHERE d.datname = 'parenting_by_study';