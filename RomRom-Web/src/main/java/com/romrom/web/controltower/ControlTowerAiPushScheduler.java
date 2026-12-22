package com.romrom.web.controltower;

import com.romrom.ai.entity.mongo.AiUsageHistory;
import com.romrom.ai.repository.mongo.AiUsageHistoryRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * AI 호출 기록 > 관제소 push, 5분마다 (#906): 오늘 호출, 실패율, 연속 실패, 호출 급증
 * 토큰 사용량을 기록하지 않아 비용은 보내지 않음. 개인정보 없음 (건수만)
 */
@Slf4j
@Component
@Profile("prod")
@RequiredArgsConstructor
public class ControlTowerAiPushScheduler {

  // 연속 실패 알림 기준 (건)
  private static final int CONSECUTIVE_FAILURE_LIMIT = 5;
  private static final int SPIKE_BASE_DAYS = 7;
  private static final double SPIKE_MULTIPLE = 3.0;
  private static final double SPIKE_FLOOR_CALLS = 100;
  private static final double SPIKE_FLOOR_USD = 1.0;

  private final AiUsageHistoryRepository aiUsageHistoryRepository;
  private final ControlTowerClient client;

  @Scheduled(fixedDelay = 300_000, initialDelay = 60_000)
  public void push() {
    if (!client.isConfigured()) {
      return;
    }
    try {
      client.post("/attention/romrom/api", Map.of(
          "schema", "attention", "version", "1.0",
          "source", Map.of("app", "romrom-server", "environment", "production"),
          "generated_at", Instant.now().truncatedTo(ChronoUnit.MILLIS).toString(),
          "items", items()));
    } catch (RuntimeException exception) {
      log.warn("[control tower] snapshot failed : error={}", exception.getClass().getSimpleName());
    }
  }

  private List<Map<String, Object>> items() {
    LocalDate today = LocalDate.now();
    long calls = aiUsageHistoryRepository.countByRequestedAtGreaterThanEqual(today.atStartOfDay());
    long failures = aiUsageHistoryRepository
        .countByRequestedAtGreaterThanEqualAndIsSuccess(today.atStartOfDay(), false);
    long callsSinceBaseStart = aiUsageHistoryRepository
        .countByRequestedAtGreaterThanEqual(today.minusDays(SPIKE_BASE_DAYS).atStartOfDay());
    double dailyAverage = (double) Math.max(0, callsSinceBaseStart - calls) / SPIKE_BASE_DAYS;
    double spikeLimit = Math.max(dailyAverage * SPIKE_MULTIPLE, SPIKE_FLOOR_CALLS);

    long consecutiveFailures = 0;
    for (AiUsageHistory history : aiUsageHistoryRepository.findTop5ByOrderByRequestedAtDesc()) {
      if (!Boolean.FALSE.equals(history.getIsSuccess())) {
        break;
      }
      consecutiveFailures++;
    }

    double costToday = costSince(today.atStartOfDay());
    double costMonth = costSince(today.withDayOfMonth(1).atStartOfDay());
    double previousCost = costSince(today.minusDays(SPIKE_BASE_DAYS).atStartOfDay()) - costToday;
    double costSpikeLimit = Math.max(previousCost / SPIKE_BASE_DAYS * SPIKE_MULTIPLE, SPIKE_FLOOR_USD);

    return List.of(
        gauge("ai.cost_today", "AI 오늘 비용", costToday, null, "USD"),
        gauge("ai.cost_month", "AI 이번 달 비용", costMonth, null, "USD"),
        gauge("ai.cost_spike", "AI 비용 급증", costToday, costSpikeLimit, "USD"),
        gauge("ai.calls_today", "AI 오늘 호출", calls, null, "회"),
        gauge("ai.failure_rate", "AI 오늘 실패율", calls == 0 ? 0 : failures * 100.0 / calls, null, "%"),
        gauge("ai.failure_streak", "AI 연속 실패", consecutiveFailures, (double) CONSECUTIVE_FAILURE_LIMIT, "회"),
        gauge("ai.calls_spike", "AI 호출 급증", calls, spikeLimit, "회"));
  }

  private double costSince(LocalDateTime since) {
    return aiUsageHistoryRepository.sumEstimatedCostUsdSince(since).stream().findFirst().orElse(0.0);
  }

  private static Map<String, Object> gauge(String key, String label, double value, Double limit, String unit) {
    Map<String, Object> item = new LinkedHashMap<>();
    item.put("key", key);
    item.put("label", label);
    item.put("kind", "gauge");
    item.put("level", limit != null && value >= limit ? "warning" : "ok");
    item.put("value", value);
    if (limit != null) {
      item.put("limit", limit);
    }
    item.put("unit", unit);
    return item;
  }
}
