-- 보관 기간 삭제 시작일 (#884): 처리방침 '바뀔 예정' 시행일(2027-01-22) 전에는 지우지 않음
DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.tables WHERE table_name = 'system_config'
    ) THEN
        INSERT INTO system_config (config_key, config_value, description)
        VALUES ('retention.deletion-start-date', '2027-01-22', '보관 기간 삭제 시작일 (yyyy-MM-dd, 한국 시간 0시부터)')
        ON CONFLICT (config_key) DO NOTHING;
    END IF;

EXCEPTION
    WHEN OTHERS THEN
        RAISE WARNING '오류 발생: %', SQLERRM;
END $$;
