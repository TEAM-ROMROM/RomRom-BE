-- 위치 좌표 보관 기간 (#924): 삭제 시각 컬럼, 삭제 스위치(꺼짐 = 건수만 기록), 접속 기록 보존 93일
DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.tables WHERE table_name = 'item'
    ) THEN
        ALTER TABLE item ADD COLUMN IF NOT EXISTS deleted_date TIMESTAMP;
        -- 기존 삭제 물품은 삭제 시각을 알 수 없어 적용 시점부터 30일을 셈 (일찍 지우지 않음)
        UPDATE item SET deleted_date = NOW() WHERE is_deleted = true AND deleted_date IS NULL;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.tables WHERE table_name = 'system_config'
    ) THEN
        INSERT INTO system_config (config_key, config_value, description)
        VALUES
            ('retention.chat-location.enabled', 'false', '채팅 위치·약속 장소 좌표 삭제 사용 여부'),
            ('retention.chat-location.days', '30', '채팅 위치 보존 일수'),
            ('retention.deleted-item-location.enabled', 'false', '삭제 물품 좌표 삭제 사용 여부'),
            ('retention.deleted-item-location.days', '30', '삭제 물품 좌표 보존 일수')
        ON CONFLICT (config_key) DO NOTHING;
        -- 통신비밀보호법 시행령 제41조②2호: 접속 로그 3개월 이상 > 93일
        UPDATE system_config SET config_value = '93'
        WHERE config_key = 'retention.login-history.days' AND config_value = '90';
    END IF;
END $$;
