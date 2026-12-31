package com.romrom.common.constant;

/**
 * system_config 테이블(Redis 캐시 system:config) 설정 키 단일 원본
 * 키 문자열 변경 시 Flyway 마이그레이션의 INSERT 키와 함께 변경
 */
public final class SystemConfigKeys {

  // 접두사 (getByPrefix 조회용)
  public static final String AI_PREFIX = "ai.";
  public static final String APP_PREFIX = "app.";

  // 서버 점검 모드
  // "true" / "false"
  public static final String SERVER_MAINTENANCE_ENABLED = "server.maintenance.enabled";
  public static final String SERVER_MAINTENANCE_MESSAGE = "server.maintenance.message";
  public static final String SERVER_MAINTENANCE_END_TIME = "server.maintenance.end-time";

  // 앱 버전·스토어
  // semver 형식 (예: 1.6.107)
  public static final String APP_MIN_VERSION = "app.min.version";
  public static final String APP_LATEST_VERSION = "app.latest.version";
  public static final String APP_STORE_ANDROID = "app.store.android";
  public static final String APP_STORE_IOS = "app.store.ios";
  // 플랫폼별 최신 버전 (스토어 출시 확인 후 갱신, 비어 있으면 app.latest.version 사용, #858)
  public static final String APP_LATEST_VERSION_IOS = "app.latest.version.ios";
  public static final String APP_LATEST_VERSION_ANDROID = "app.latest.version.android";

  // AI 프로바이더
  public static final String AI_PRIMARY_PROVIDER = "ai.primary.provider";
  public static final String AI_FALLBACK_PROVIDER = "ai.fallback.provider";
  public static final String AI_OLLAMA_ENABLED = "ai.ollama.enabled";
  public static final String AI_OLLAMA_BASE_URL = "ai.ollama.base-url";
  public static final String AI_OLLAMA_CHAT_MODEL = "ai.ollama.chat-model";
  public static final String AI_OLLAMA_EMBEDDING_MODEL = "ai.ollama.embedding-model";
  public static final String AI_VERTEX_ENABLED = "ai.vertex.enabled";
  public static final String AI_VERTEX_GENERATION_MODEL = "ai.vertex.generation-model";
  public static final String AI_VERTEX_EMBEDDING_MODEL = "ai.vertex.embedding-model";
  public static final String AI_VERTEX_GENERATION_LOCATION = "ai.vertex.generation-location";
  public static final String AI_VERTEX_EMBEDDING_LOCATION = "ai.vertex.embedding-location";

  // AI 프롬프트
  // {{INPUT_TEXT}} 치환 템플릿
  public static final String AI_PROMPT_PRICE_PREDICTION_INSTRUCTION = "ai.prompt.price-prediction.instruction";

  // 채팅 행동 추천 (비어 있으면 yml 기본값 사용)
  public static final String CHAT_RECOMMENDATION_PROMPT_INSTRUCTION = "ai.chat.recommendation.prompt.instruction";
  // "true" / "false"
  public static final String CHAT_RECOMMENDATION_PROMPT_ENABLED = "ai.chat.recommendation.prompt.enabled";
  public static final String CHAT_RECOMMENDATION_MODEL = "ai.chat.recommendation.model";
  public static final String CHAT_RECOMMENDATION_LLM_COOLDOWN_SECONDS = "ai.chat.recommendation.llm-cooldown-seconds";
  public static final String CHAT_RECOMMENDATION_SAME_ACTION_COOLDOWN_SECONDS =
      "ai.chat.recommendation.same-action-cooldown-seconds";
  public static final String CHAT_RECOMMENDATION_CACHE_TTL_SECONDS = "ai.chat.recommendation.cache-ttl-seconds";
  public static final String CHAT_RECOMMENDATION_TRADE_COMPLETION_INACTIVITY_SECONDS =
      "ai.chat.recommendation.trade-completion-inactivity-seconds";
  public static final String CHAT_RECOMMENDATION_TRADE_COMPLETION_RETRY_COOLDOWN_SECONDS =
      "ai.chat.recommendation.trade-completion-retry-cooldown-seconds";

  // 이미지 압축·업로드
  public static final String IMAGE_COMPRESS_SKIP_CONTENT_TYPE = "image.compress.skip-content-type";
  // 압축 스킵 최대 용량 (byte, 0 이상)
  public static final String IMAGE_COMPRESS_SKIP_MAX_SIZE_BYTES = "image.compress.skip-max-size-bytes";
  // 업로드 스레드풀 크기 (서버 재시작 시 반영)
  public static final String IMAGE_UPLOAD_PARALLEL_POOL_SIZE = "image.upload.parallel-pool-size";

  // 관리자 알림·SMTP
  public static final String ADMIN_ALERT_EMAIL = "admin.alert.email";
  // 같은 신고 대상 알림 재발송 간격 (분)
  public static final String ADMIN_ALERT_THROTTLE_MINUTES = "admin.alert.throttle.minutes";
  public static final String MAIL_SMTP_HOST = "mail.smtp.host";
  public static final String MAIL_SMTP_PORT = "mail.smtp.port";
  public static final String MAIL_SMTP_USERNAME = "mail.smtp.username";
  public static final String MAIL_SMTP_PASSWORD = "mail.smtp.password";

  // UGC 필터
  // 정규식 패턴 JSON 배열 (예: ["욕설1", "욕설2"])
  public static final String UGC_FILTER_PATTERNS = "ugc.filter.patterns";

  // 동네 인증 (#858)
  // "true" 일 때만 미인증 회원의 물품 등록·교환 요청·채팅방 생성 거부 (없음·그 외 값 > 거부 안 함)
  public static final String LOCATION_VERIFICATION_ENFORCED = "location.verification.enforced";

  // 닉네임 규칙 (#862)
  // 서버 검증 (2~20자, 허용 문자, 예약어) "true" / "false", 기본 false (구버전 앱 보호)
  public static final String MEMBER_NICKNAME_RULE_ENFORCED = "member.nickname.rule-enforced";

  private SystemConfigKeys() {
  }

  // 보관 기간 삭제 시작일 (yyyy-MM-dd, KST 0시부터). 이 날 전·값 없음·형식 오류면 스위치가 켜져 있어도 건수만 기록
  public static final String RETENTION_DELETION_START_DATE = "retention.deletion-start-date";
  // 보관 기간 정리 배치 (#884, #885): "true" 일 때만 삭제, 꺼짐이면 대상 건수만 로그
  public static final String RETENTION_CHAT_ROOM_ENABLED = "retention.chat-room.enabled";
  // 양쪽이 나간 채팅방 보존 일수
  public static final String RETENTION_CHAT_ROOM_DAYS = "retention.chat-room.days";
  // 채팅방 아카이브(.json.gz) 보존 일수
  public static final String RETENTION_CHAT_ARCHIVE_DAYS = "retention.chat-archive.days";
  public static final String RETENTION_LOGIN_HISTORY_ENABLED = "retention.login-history.enabled";
  public static final String RETENTION_LOGIN_HISTORY_DAYS = "retention.login-history.days";
  public static final String RETENTION_AI_USAGE_ENABLED = "retention.ai-usage.enabled";
  public static final String RETENTION_AI_USAGE_DAYS = "retention.ai-usage.days";
  public static final String RETENTION_ADMIN_AUDIT_ENABLED = "retention.admin-audit.enabled";
  public static final String RETENTION_ADMIN_AUDIT_DAYS = "retention.admin-audit.days";
  // 채팅으로 보낸 위치·약속 장소: 좌표와 장소명만 비움 (#924)
  public static final String RETENTION_CHAT_LOCATION_ENABLED = "retention.chat-location.enabled";
  public static final String RETENTION_CHAT_LOCATION_DAYS = "retention.chat-location.days";
  // 삭제한 물품의 거래 희망 장소 좌표 (#924)
  public static final String RETENTION_DELETED_ITEM_LOCATION_ENABLED = "retention.deleted-item-location.enabled";
  public static final String RETENTION_DELETED_ITEM_LOCATION_DAYS = "retention.deleted-item-location.days";
}
