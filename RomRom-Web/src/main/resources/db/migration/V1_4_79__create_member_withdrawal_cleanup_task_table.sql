-- 탈퇴 외부 정리 작업 (#881)
-- member_withdrawal_cleanup_task: 탈퇴 트랜잭션에서 저장, 남은 단계가 없으면 행 삭제 (미완료 행은 유지하며 재시도)
-- 새 테이블만 추가 > 구버전 서버는 사용하지 않아 함께 떠도 안전
-- 컬럼 이름은 JPA 엔티티 명명과 동일 (ddl-auto update 와 충돌 없음), 재실행해도 안전

DO $$
BEGIN
    -- member 테이블이 아직 없는 새 DB > 건너뜀 (JPA가 생성)
    IF EXISTS (
        SELECT 1 FROM information_schema.tables WHERE table_name = 'member'
    ) AND NOT EXISTS (
        SELECT 1 FROM information_schema.tables WHERE table_name = 'member_withdrawal_cleanup_task'
    ) THEN
        CREATE TABLE member_withdrawal_cleanup_task (
            member_withdrawal_cleanup_task_id UUID PRIMARY KEY,
            created_date TIMESTAMP(6) NOT NULL,
            updated_date TIMESTAMP(6) NOT NULL,
            member_id UUID NOT NULL,
            email VARCHAR(255),
            firebase_uid VARCHAR(255),
            file_urls TEXT,
            pending_steps TEXT NOT NULL,
            attempt_count INTEGER NOT NULL,
            next_attempt_at TIMESTAMP(6) NOT NULL
        );
        RAISE NOTICE 'member_withdrawal_cleanup_task 테이블 생성';
    END IF;

EXCEPTION
    WHEN OTHERS THEN
        RAISE WARNING 'V1_4_79 member_withdrawal_cleanup_task 마이그레이션 오류: %', SQLERRM;
END $$;
