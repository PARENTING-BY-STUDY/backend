-- 기본 postgres DB 콘솔에서 Auto-commit으로 한 문장씩 실행합니다.
-- parenting_by_study_dev가 이미 존재하면 CREATE DATABASE 문장은 실행하지 않습니다.
SELECT datname FROM pg_database WHERE datname = 'parenting_by_study_dev';
CREATE DATABASE parenting_by_study_dev ENCODING 'UTF8';
ALTER DATABASE parenting_by_study_dev SET timezone TO 'Asia/Seoul';

