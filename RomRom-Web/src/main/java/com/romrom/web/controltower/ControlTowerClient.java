package com.romrom.web.controltower;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 관제소 POST (이벤트·확인할 일 공통): X-Control-Token, 3초 연결·5초 읽기 제한 (#906)
 * 토큰이 비면 아무것도 보내지 않음. 실패 로그는 WARN (ERROR 로 남기면 알림이 다시 알림을 만듦)
 */
@Slf4j
@Component
public class ControlTowerClient {

  private static final String BASE_URL = "https://ai.suhsaechan.kr/api/flask/control";

  private final String eventToken;
  private final HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
  private final ObjectMapper objectMapper;

  public ControlTowerClient(@Value("${CONTROL_TOWER_EVENT_TOKEN:}") String eventToken, ObjectMapper objectMapper) {
    this.objectMapper = objectMapper;
    this.eventToken = eventToken.trim();
  }

  public boolean isConfigured() {
    return !eventToken.isEmpty();
  }

  public void post(String path, Object body) {
    if (!isConfigured()) {
      return;
    }
    try {
      HttpRequest request = HttpRequest.newBuilder(URI.create(BASE_URL + path))
          .timeout(Duration.ofSeconds(5))
          .header("Content-Type", "application/json; charset=UTF-8")
          .header("X-Control-Token", eventToken)
          .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
          .build();
      int status = httpClient.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
      if (status / 100 != 2) {
        log.warn("[control tower] rejected : path={}, status={}", path, status);
      }
    } catch (InterruptedException interruptedException) {
      Thread.currentThread().interrupt();
    } catch (Exception exception) {
      log.warn("[control tower] send failed : path={}, error={}", path, exception.getClass().getSimpleName());
    }
  }
}
