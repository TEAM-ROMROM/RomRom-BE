-- 탈퇴 비식별 처리 시각 (#881): 탈퇴 회원 대상 신고 1년 보관 후 파기 기준
-- 컬럼 추가만 > 구버전 서버는 이 컬럼을 읽지 않아 함께 떠도 안전, 되돌릴 때는 컬럼을 그대로 둠
-- 컬럼 이름은 JPA 엔티티 명명과 동일 (ddl-auto update 와 충돌 없음), 재실행해도 안전

DO $$
BEGIN
    -- member 테이블이 아직 없는 새 DB > 건너뜀 (JPA가 생성)
    IF EXISTS (
        SELECT 1 FROM information_schema.tables WHERE table_name = 'member'
    ) THEN
        ALTER TABLE member ADD COLUMN IF NOT EXISTS withdrawn_at TIMESTAMP(6);
    END IF;

EXCEPTION
    WHEN OTHERS THEN
        RAISE WARNING 'V1_4_80 member.withdrawn_at 마이그레이션 오류: %', SQLERRM;
END $$;
