-- 보관 기간 정리 설정 (#884, #885): 삭제 스위치는 모두 꺼짐, 켜는 것은 관리자 결정
-- 행 추가만 > 구버전 서버는 읽지 않음, 재실행해도 안전
DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.tables WHERE table_name = 'system_config'
    ) THEN
        INSERT INTO system_config (config_key, config_value, description)
        VALUES
            ('retention.chat-room.enabled', 'false', '양쪽이 나간 채팅방 삭제 사용 여부'),
            ('retention.chat-room.days', '30', '나간 채팅방 보존 일수'),
            ('retention.chat-archive.days', '90', '채팅방 아카이브 파일 보존 일수'),
            ('retention.login-history.enabled', 'false', '접속 기록 삭제 사용 여부'),
            ('retention.login-history.days', '90', '접속 기록 보존 일수'),
            ('retention.ai-usage.enabled', 'false', 'AI 처리 기록 삭제 사용 여부'),
            ('retention.ai-usage.days', '90', 'AI 처리 기록 보존 일수'),
            ('retention.admin-audit.enabled', 'false', '관리자 접속 기록 삭제 사용 여부'),
            ('retention.admin-audit.days', '730', '관리자 접속 기록 보존 일수')
        ON CONFLICT (config_key) DO NOTHING;
    END IF;

EXCEPTION
    WHEN OTHERS THEN
        RAISE WARNING 'V1_4_81 보관 기간 설정 마이그레이션 오류: %', SQLERRM;
END $$;
