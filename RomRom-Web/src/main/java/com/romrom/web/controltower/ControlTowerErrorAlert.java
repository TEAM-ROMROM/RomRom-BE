package com.romrom.web.controltower;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.core.AppenderBase;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * ERROR 로그 > 관제소 오류 알림 (#906): 같은 원인은 30분에 한 번, 별도 스레드에서 발송
 * 로그 문구·예외 메시지는 보내지 않음 (개인정보 방지), 로거 이름과 예외 종류만
 */
@Component
public class ControlTowerErrorAlert extends AppenderBase<ILoggingEvent> {

  private static final Duration COOLDOWN = Duration.ofMinutes(30);
  private static final int QUEUE_CAPACITY = 20;
  private static final int CAUSE_LIMIT = 200;

  private final ControlTowerClient client;
  private final Map<String, Instant> lastSentAtByCause = new ConcurrentHashMap<>();
  // 넘치면 버림 (요청 스레드를 막지 않음)
  private final ExecutorService sendExecutor = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
      new ArrayBlockingQueue<>(QUEUE_CAPACITY), new ThreadPoolExecutor.DiscardPolicy());

  public ControlTowerErrorAlert(ControlTowerClient client) {
    this.client = client;
  }

  @PostConstruct
  void attach() {
    if (!client.isConfigured()) {
      return;
    }
    LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
    setContext(context);
    setName("control-tower-error");
    start();
    context.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME).addAppender(this);
  }

  @PreDestroy
  void detach() {
    stop();
    sendExecutor.shutdown();
  }

  @Override
  protected void append(ILoggingEvent event) {
    if (!event.getLevel().isGreaterOrEqual(Level.ERROR)) {
      return;
    }
    IThrowableProxy throwable = event.getThrowableProxy();
    String source = event.getLoggerName();
    String cause = throwable == null ? "" : throwable.getClassName();
    String key = source + ":" + cause;
    Instant now = Instant.now();
    Instant lastSentAt = lastSentAtByCause.get(key);
    if (lastSentAt != null && lastSentAt.plus(COOLDOWN).isAfter(now)) {
      return;
    }
    if (lastSentAtByCause.size() > CAUSE_LIMIT) {
      lastSentAtByCause.clear();
    }
    lastSentAtByCause.put(key, now);
    String shortSource = source.substring(source.lastIndexOf('.') + 1);
    String shortCause = cause.substring(cause.lastIndexOf('.') + 1);
    sendExecutor.execute(() -> client.post("/events", Map.of(
        "project", "romrom", "kind", "error", "severity", "warning",
        "title", "[RomRom 장애] 서버 오류 " + shortSource,
        "body", "로거: " + source + (shortCause.isEmpty() ? "" : "\n예외: " + shortCause))));
  }
}
