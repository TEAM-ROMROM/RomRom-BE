package com.romrom.application.service;

import com.romrom.ai.entity.mongo.AiUsageHistory;
import com.romrom.chat.entity.postgres.ChatRoom;
import com.romrom.chat.repository.postgres.ChatRoomRepository;
import com.romrom.chat.service.ChatRoomService;
import com.romrom.common.constant.SystemConfigKeys;
import com.romrom.common.repository.AdminAuditLogRepository;
import com.romrom.common.service.SystemConfigCacheService;
import com.romrom.member.entity.mongo.LoginHistory;
import com.romrom.report.enums.ReportStatus;
import com.romrom.report.repository.ChatMessageReportRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

/**
 * 보관 기간 정리: 채팅방, 접속 기록, AI 처리 기록, 관리자 접속 기록
 * 항목마다 대상 건수 확인 > 스위치 꺼짐이면 종료 > 삭제 (삭제는 되돌릴 수 없음)
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RetentionCleanupService {

  // 기본 보존 일수 (system_config 값 우선)
  private static final int DEFAULT_CHAT_ROOM_DAYS = 30;
  private static final int DEFAULT_CHAT_ARCHIVE_DAYS = 90;
  private static final int DEFAULT_LOGIN_HISTORY_DAYS = 90;
  private static final int DEFAULT_AI_USAGE_DAYS = 90;
  private static final int DEFAULT_ADMIN_AUDIT_DAYS = 730;
  // 1회 실행에서 지우는 채팅방 상한
  private static final int MAX_CHAT_ROOMS_PER_RUN = 100;
  // 처리가 끝나지 않은 신고: 해당 채팅방은 보존
  private static final Set<ReportStatus> OPEN_REPORT_STATUSES = Set.of(ReportStatus.PENDING, ReportStatus.PROCESSING);

  private final SystemConfigCacheService systemConfigCacheService;
  private final ChatRoomRepository chatRoomRepository;
  private final ChatRoomService chatRoomService;
  private final ChatRoomArchiveService chatRoomArchiveService;
  private final ChatMessageReportRepository chatMessageReportRepository;
  private final AdminAuditLogRepository adminAuditLogRepository;
  private final MongoTemplate mongoTemplate;

  // 항목별 정리 (하나가 실패해도 나머지는 계속)
  public void cleanupExpiredRecords() {
    runSafely("chat room", this::cleanupChatRooms);
    runSafely("chat archive", this::cleanupChatArchives);
    runSafely("login history", () -> cleanupMongoRecords("login history", LoginHistory.class, "loginAt",
        SystemConfigKeys.RETENTION_LOGIN_HISTORY_ENABLED,
        SystemConfigKeys.RETENTION_LOGIN_HISTORY_DAYS, DEFAULT_LOGIN_HISTORY_DAYS));
    runSafely("ai usage", () -> cleanupMongoRecords("ai usage", AiUsageHistory.class, "requestedAt",
        SystemConfigKeys.RETENTION_AI_USAGE_ENABLED,
        SystemConfigKeys.RETENTION_AI_USAGE_DAYS, DEFAULT_AI_USAGE_DAYS));
    runSafely("admin audit", this::cleanupAdminAuditLogs);
  }

  private void cleanupChatRooms() {
    LocalDateTime threshold = expiryThreshold(SystemConfigKeys.RETENTION_CHAT_ROOM_DAYS, DEFAULT_CHAT_ROOM_DAYS);
    Set<UUID> reportedChatRoomIds = chatMessageReportRepository.findChatRoomIdsByStatusIn(OPEN_REPORT_STATUSES);
    List<ChatRoom> expiredRooms = chatRoomRepository.findCleanupTargets(threshold).stream()
        .filter(room -> !reportedChatRoomIds.contains(room.getChatRoomId()))
        .toList();
    boolean isEnabled = isDeletionEnabled(SystemConfigKeys.RETENTION_CHAT_ROOM_ENABLED);
    log.info("[retention] chat room : expired={}, deletionEnabled={}", expiredRooms.size(), isEnabled);
    if (!isEnabled) {
      return;
    }

    int deletedCount = 0;
    for (ChatRoom expiredRoom : expiredRooms.stream().limit(MAX_CHAT_ROOMS_PER_RUN).toList()) {
      try {
        // 아카이브 먼저: 실패하면 삭제하지 않고 다음 실행에서 재시도
        chatRoomArchiveService.archiveToFile(expiredRoom);
        chatRoomService.physicalDelete(expiredRoom.getChatRoomId());
        deletedCount++;
      } catch (Exception cleanupException) {
        log.warn("[retention] chat room failed : roomId={}, error={}",
            expiredRoom.getChatRoomId(), cleanupException.getMessage());
      }
    }
    log.info("[retention] chat room deleted : count={}", deletedCount);
  }

  // 아카이브 파일: 채팅방 삭제 스위치를 따름
  private void cleanupChatArchives() throws Exception {
    boolean isEnabled = isDeletionEnabled(SystemConfigKeys.RETENTION_CHAT_ROOM_ENABLED);
    LocalDateTime threshold =
        expiryThreshold(SystemConfigKeys.RETENTION_CHAT_ARCHIVE_DAYS, DEFAULT_CHAT_ARCHIVE_DAYS);
    int expiredCount = chatRoomArchiveService.deleteArchivesOlderThan(threshold, isEnabled);
    log.info("[retention] chat archive : expired={}, deletionEnabled={}", expiredCount, isEnabled);
  }

  private void cleanupMongoRecords(String recordName, Class<?> recordType, String timeField,
      String enabledKey, String daysKey, int defaultDays) {
    Query expiredQuery = Query.query(Criteria.where(timeField).lt(expiryThreshold(daysKey, defaultDays)));
    long expiredCount = mongoTemplate.count(expiredQuery, recordType);
    boolean isEnabled = isDeletionEnabled(enabledKey);
    log.info("[retention] {} : expired={}, deletionEnabled={}", recordName, expiredCount, isEnabled);
    if (isEnabled && expiredCount > 0) {
      long deletedCount = mongoTemplate.remove(expiredQuery, recordType).getDeletedCount();
      log.info("[retention] {} deleted : count={}", recordName, deletedCount);
    }
  }

  private void cleanupAdminAuditLogs() {
    LocalDateTime threshold =
        expiryThreshold(SystemConfigKeys.RETENTION_ADMIN_AUDIT_DAYS, DEFAULT_ADMIN_AUDIT_DAYS);
    long expiredCount = adminAuditLogRepository.countByCreatedDateBefore(threshold);
    boolean isEnabled = isDeletionEnabled(SystemConfigKeys.RETENTION_ADMIN_AUDIT_ENABLED);
    log.info("[retention] admin audit : expired={}, deletionEnabled={}", expiredCount, isEnabled);
    if (isEnabled && expiredCount > 0) {
      log.info("[retention] admin audit deleted : count={}", adminAuditLogRepository.deleteCreatedBefore(threshold));
    }
  }

  private LocalDateTime expiryThreshold(String daysKey, int defaultDays) {
    return LocalDateTime.now().minusDays(systemConfigCacheService.getPositiveIntOrDefault(daysKey, defaultDays));
  }

  private boolean isDeletionEnabled(String enabledKey) {
    return Boolean.parseBoolean(systemConfigCacheService.getOrDefault(enabledKey, "false"));
  }

  private void runSafely(String recordName, CleanupStep step) {
    try {
      step.run();
    } catch (Exception cleanupException) {
      log.error("[retention] {} failed : {}", recordName, cleanupException.getMessage(), cleanupException);
    }
  }

  @FunctionalInterface
  private interface CleanupStep {
    void run() throws Exception;
  }
}
