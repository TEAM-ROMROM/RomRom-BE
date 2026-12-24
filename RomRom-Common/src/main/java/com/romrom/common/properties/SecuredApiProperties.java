package com.romrom.common.properties;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * SecuredApi 서명 검증 설정
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "secured-api")
public class SecuredApiProperties {

  /**
   * 디버그 로그 WebSocket 서명 키 (앱에 들어갈 수 있는 값 > 비밀로 간주하지 않음)
   */
  private String secretKey;

  /**
   * @SecuredApi(변경 API) 서명 키: CI 전용, 앱에 넣지 않음. 미설정 > 전부 거부
   */
  private String ciSecretKey;

  /**
   * /ws/debug-logs 사용 여부 (기본 끔, 관리자는 /ws/admin-logs 사용)
   */
  private boolean debugLogStreamEnabled = false;

  /**
   * 타임스탬프 만료 시간 (밀리초, 기본값: 5분)
   */
  private long expirationTime = 300000L;
}
