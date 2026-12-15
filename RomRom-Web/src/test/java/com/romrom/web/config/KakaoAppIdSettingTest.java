package com.romrom.web.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

// kakao.app-id: 커밋된 설정에서 읽고 환경 변수로 덮어씀
class KakaoAppIdSettingTest {

  @Test
  void appIdSlotExistsInCommittedSettings() throws Exception {
    assertThat(environment(Map.of()).getProperty("kakao.app-id")).isNotNull();
  }

  @Test
  void committedValueIsNumericSoProdStarts() throws Exception {
    assertThat(environment(Map.of()).getProperty("kakao.app-id")).matches("[0-9]+");
  }

  @Test
  void environmentVariableOverridesTheCommittedValue() throws Exception {
    assertThat(environment(Map.of("KAKAO_APP_ID", "12345")).getProperty("kakao.app-id")).isEqualTo("12345");
  }

  private StandardEnvironment environment(Map<String, Object> environmentVariables) throws Exception {
    StandardEnvironment environment = new StandardEnvironment();
    environment.getPropertySources().addFirst(new MapPropertySource("testEnvironment", environmentVariables));
    new YamlPropertySourceLoader().load("application", new ClassPathResource("application.yml"))
        .forEach(environment.getPropertySources()::addLast);
    return environment;
  }
}
