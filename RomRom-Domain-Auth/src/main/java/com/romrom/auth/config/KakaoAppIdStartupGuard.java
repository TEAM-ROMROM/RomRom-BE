package com.romrom.auth.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

/**
 * 운영 시작 조건: kakao.app-id 숫자 값 (없으면 시작 실패 > 배포 헬스체크 실패, 기존 버전 유지)
 * 비어 있으면 일부 카카오 회원만 로그인이 막히고 드러나지 않음
 */
@Component
public class KakaoAppIdStartupGuard {

  private static final String PRODUCTION_PROFILE = "prod";
  private static final String KAKAO_APP_ID_PATTERN = "[0-9]+";

  public KakaoAppIdStartupGuard(Environment environment, @Value("${kakao.app-id:}") String kakaoAppId) {
    if (environment.acceptsProfiles(Profiles.of(PRODUCTION_PROFILE)) && !kakaoAppId.matches(KAKAO_APP_ID_PATTERN)) {
      throw new IllegalStateException("kakao.app-id must be the numeric Kakao app id in prod (env KAKAO_APP_ID)");
    }
  }
}
