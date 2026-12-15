package com.romrom.auth.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class KakaoAppIdStartupGuardTest {

  @ParameterizedTest
  @CsvSource({
      "prod, '', true",
      "prod, abc123, true",
      "prod, '12 3', true",
      "prod, 123456, false",
      "prod, 1198813, false",
      "test, '', false",
      "dev, abc, false"
  })
  void prodStartsOnlyWithNumericKakaoAppId(String profile, String appId, boolean isStartupFailure) {
    new ApplicationContextRunner()
        .withBean(KakaoAppIdStartupGuard.class)
        .withPropertyValues("spring.profiles.active=" + profile, "kakao.app-id=" + appId)
        .run(context -> assertThat(context.getStartupFailure() != null).isEqualTo(isStartupFailure));
  }
}
