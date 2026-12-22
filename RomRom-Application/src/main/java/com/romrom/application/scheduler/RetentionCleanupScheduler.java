package com.romrom.application.scheduler;

import com.romrom.application.service.RetentionCleanupService;
import com.romrom.common.constant.ServiceTimeZone;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 보관 기간 지난 기록 정리 (#884, #885): 매일 새벽 4시 30분
 * 대상 건수는 항상 로그, 삭제는 항목별 system_config 스위치가 "true" 일 때만
 */
@Component
@RequiredArgsConstructor
public class RetentionCleanupScheduler {

  private final RetentionCleanupService retentionCleanupService;

  @Scheduled(cron = "0 30 4 * * *", zone = ServiceTimeZone.KST_ZONE_ID_NAME)
  public void cleanupExpiredRecords() {
    retentionCleanupService.cleanupExpiredRecords();
  }
}
