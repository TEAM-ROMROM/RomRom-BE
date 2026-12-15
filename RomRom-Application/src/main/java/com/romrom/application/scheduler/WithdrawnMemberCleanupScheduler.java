package com.romrom.application.scheduler;

import com.romrom.application.service.WithdrawnMemberCleanupProcessor;
import com.romrom.common.constant.ServiceTimeZone;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 탈퇴 정리 작업: 5분마다 실패 작업 재시도, 한도 초과 작업은 정시에 알림(행 유지) (#881)
 * 작업 선점 방식 > 블루그린 두 인스턴스 동시 실행에도 1회만 처리
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class WithdrawnMemberCleanupScheduler {

  private final WithdrawnMemberCleanupProcessor withdrawnMemberCleanupProcessor;

  @Scheduled(cron = "30 */5 * * * *", zone = ServiceTimeZone.KST_ZONE_ID_NAME)
  public void retryWithdrawalCleanup() {
    try {
      // 오래 실패한 작업 알림은 시간당 1회 (5분 주기 중 정시 실행분)
      if (LocalDateTime.now().getMinute() < 5) {
        withdrawnMemberCleanupProcessor.reportOverdueTasks();
      }
      withdrawnMemberCleanupProcessor.retryDueTasks();
    } catch (RuntimeException cleanupException) {
      log.warn("[member withdrawal] cleanup scheduler failed : {}", cleanupException.getMessage());
    }
  }
}
