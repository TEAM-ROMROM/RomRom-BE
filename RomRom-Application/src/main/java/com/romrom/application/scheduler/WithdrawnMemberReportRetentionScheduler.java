package com.romrom.application.scheduler;

import com.romrom.application.service.WithdrawnMemberReportRetentionService;
import com.romrom.common.constant.ServiceTimeZone;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 탈퇴 회원 신고 보관 만료 파기: 매일 04:20 (삭제는 멱등 > 블루그린 동시 실행에도 안전) (#881)
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class WithdrawnMemberReportRetentionScheduler {

  private final WithdrawnMemberReportRetentionService withdrawnMemberReportRetentionService;

  @Scheduled(cron = "0 20 4 * * *", zone = ServiceTimeZone.KST_ZONE_ID_NAME)
  public void destroyExpiredWithdrawnMemberReports() {
    try {
      withdrawnMemberReportRetentionService.destroyExpiredReports();
    } catch (RuntimeException retentionFailure) {
      log.error("[withdrawn report retention] failed : {}", retentionFailure.getMessage());
    }
  }
}
