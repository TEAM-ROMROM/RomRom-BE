package com.romrom.application.service;

import com.romrom.ai.entity.mongo.AiUsageHistory;
import com.romrom.chat.entity.mongo.ChatMessage;
import com.romrom.chat.entity.postgres.ChatRoom;
import com.romrom.chat.repository.postgres.ChatRoomRepository;
import com.romrom.chat.service.ChatAppointmentContentFormatter;
import com.romrom.chat.service.ChatRoomService;
import com.romrom.common.constant.ServiceTimeZone;
import com.romrom.common.constant.SystemConfigKeys;
import com.romrom.common.repository.AdminAuditLogRepository;
import com.romrom.common.service.SystemConfigCacheService;
import com.romrom.item.repository.postgres.ItemRepository;
import com.romrom.member.entity.mongo.LoginHistory;
import com.romrom.report.enums.ReportStatus;
import com.romrom.report.repository.ChatMessageReportRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

/**
 * 보관 기간 정리: 채팅방, 접속 기록, AI 처리 기록, 관리자 접속 기록, 위치 좌표(채팅·삭제 물품)
 * 항목마다 대상 건수 확인 > 스위치 꺼짐이면 종료 > 삭제 (삭제는 되돌릴 수 없음)
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RetentionCleanupService {

  // 기본 보존 일수 (system_config 값 우선)
  private static final int DEFAULT_CHAT_ROOM_DAYS = 30;
  private static final int DEFAULT_CHAT_ARCHIVE_DAYS = 90;
  // 통신비밀보호법 시행령 제41조②2호: 접속 로그 3개월 이상 (최대 92일) > 93일
  private static final int DEFAULT_LOGIN_HISTORY_DAYS = 93;
  private static final int DEFAULT_AI_USAGE_DAYS = 90;
  private static final int DEFAULT_ADMIN_AUDIT_DAYS = 730;
  private static final int DEFAULT_CHAT_LOCATION_DAYS = 30;
  private static final int DEFAULT_DELETED_ITEM_LOCATION_DAYS = 30;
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
  private final ItemRepository itemRepository;

  // 항목별 정리 (하나가 실패해도 나머지는 계속)
  public void cleanupExpiredRecords() {
    log.info("[retention] deletion start : date={}, isStarted={}",
        systemConfigCacheService.get(SystemConfigKeys.RETENTION_DELETION_START_DATE), hasDeletionStarted());
    // 좌표·장소명 정리 먼저 (채팅방 아카이브에 지울 글이 옮겨지지 않게, #924)
    runSafely("chat location", this::clearChatLocations);
    runSafely("chat room", this::cleanupChatRooms);
    runSafely("chat archive", this::cleanupChatArchives);
    runSafely("login history", () -> cleanupMongoRecords("login history", LoginHistory.class, "loginAt",
        SystemConfigKeys.RETENTION_LOGIN_HISTORY_ENABLED,
        SystemConfigKeys.RETENTION_LOGIN_HISTORY_DAYS, DEFAULT_LOGIN_HISTORY_DAYS));
    runSafely("ai usage", () -> cleanupMongoRecords("ai usage", AiUsageHistory.class, "requestedAt",
        SystemConfigKeys.RETENTION_AI_USAGE_ENABLED,
        SystemConfigKeys.RETENTION_AI_USAGE_DAYS, DEFAULT_AI_USAGE_DAYS));
    runSafely("admin audit", this::cleanupAdminAuditLogs);
    runSafely("deleted item location", this::clearDeletedItemLocations);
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

  // 채팅 위치 메시지·약속 장소: 보낸 지 보관 기간이 지나면 좌표와 장소명(본문 포함)만 비움 (대화는 남김, 처리 중 신고 채팅방 제외)
  private void clearChatLocations() {
    LocalDateTime threshold =
        expiryThreshold(SystemConfigKeys.RETENTION_CHAT_LOCATION_DAYS, DEFAULT_CHAT_LOCATION_DAYS);
    Set<UUID> reportedChatRoomIds = chatMessageReportRepository.findChatRoomIdsByStatusIn(OPEN_REPORT_STATUSES);
    Query messageQuery = Query.query(Criteria.where("createdDate").lt(threshold)
        .and("chatRoomId").nin(reportedChatRoomIds)
        .and("latitude").ne(null));
    // 약속 시각이 아직 남은 약속은 장소 유지
    Query appointmentQuery = Query.query(Criteria.where("createdDate").lt(threshold)
        .and("chatRoomId").nin(reportedChatRoomIds)
        .and("appointment.appointmentAt").lt(threshold)
        .orOperator(Criteria.where("appointment.latitude").ne(null), Criteria.where("appointment.placeName").ne(null)));
    long messageCount = mongoTemplate.count(messageQuery, ChatMessage.class);
    long appointmentCount = mongoTemplate.count(appointmentQuery, ChatMessage.class);
    boolean isEnabled = isDeletionEnabled(SystemConfigKeys.RETENTION_CHAT_LOCATION_ENABLED);
    log.info("[retention] chat location : expiredMessages={}, expiredAppointments={}, deletionEnabled={}",
        messageCount, appointmentCount, isEnabled);
    if (!isEnabled) {
      return;
    }
    long clearedMessages = mongoTemplate
        .updateMulti(messageQuery, new Update().unset("latitude").unset("longitude"), ChatMessage.class)
        .getModifiedCount();
    long clearedAppointments = clearAppointmentPlaces(appointmentQuery);
    log.info("[retention] chat location cleared : messages={}, appointments={}", clearedMessages, clearedAppointments);
  }

  // 약속 1건씩: 좌표·장소명 비움 + 본문의 장소명 제거 (읽은 뒤 본문이 바뀐 건은 다음 실행)
  private long clearAppointmentPlaces(Query appointmentQuery) {
    long clearedCount = 0;
    for (ChatMessage appointmentMessage : mongoTemplate.find(appointmentQuery, ChatMessage.class)) {
      Query unchangedMessageQuery = Query.query(Criteria.where("_id").is(appointmentMessage.getChatMessageId())
          .and("content").is(appointmentMessage.getContent()));
      Update clearPlace = new Update()
          .unset("appointment.latitude").unset("appointment.longitude").unset("appointment.placeName")
          .set("content", ChatAppointmentContentFormatter.removePlaceName(
              appointmentMessage.getContent(), appointmentMessage.getAppointment().getPlaceName()));
      clearedCount += mongoTemplate.updateFirst(unchangedMessageQuery, clearPlace, ChatMessage.class).getModifiedCount();
    }
    return clearedCount;
  }

  // 삭제한 물품: 삭제 후 보관 기간이 지나면 거래 희망 장소 좌표만 비움
  private void clearDeletedItemLocations() {
    LocalDateTime threshold = expiryThreshold(
        SystemConfigKeys.RETENTION_DELETED_ITEM_LOCATION_DAYS, DEFAULT_DELETED_ITEM_LOCATION_DAYS);
    long expiredCount = itemRepository.countExpiredDeletedItemLocations(threshold);
    boolean isEnabled = isDeletionEnabled(SystemConfigKeys.RETENTION_DELETED_ITEM_LOCATION_ENABLED);
    log.info("[retention] deleted item location : expired={}, deletionEnabled={}", expiredCount, isEnabled);
    if (isEnabled && expiredCount > 0) {
      log.info("[retention] deleted item location cleared : count={}",
          itemRepository.clearExpiredDeletedItemLocations(threshold));
    }
  }

  private LocalDateTime expiryThreshold(String daysKey, int defaultDays) {
    return LocalDateTime.now().minusDays(systemConfigCacheService.getPositiveIntOrDefault(daysKey, defaultDays));
  }

  // 삭제 조건 2개: 시작일 도달, 항목 스위치 켜짐
  private boolean isDeletionEnabled(String enabledKey) {
    return hasDeletionStarted()
        && Boolean.parseBoolean(systemConfigCacheService.getOrDefault(enabledKey, "false"));
  }

  // 처리방침 시행일 전에는 지우지 않음 (값 없음·형식 오류도 지우지 않음)
  private boolean hasDeletionStarted() {
    String startDate = systemConfigCacheService.get(SystemConfigKeys.RETENTION_DELETION_START_DATE);
    if (startDate == null || startDate.isBlank()) {
      return false;
    }
    try {
      return !LocalDate.now(ServiceTimeZone.KST_ZONE_ID).isBefore(LocalDate.parse(startDate.trim()));
    } catch (DateTimeParseException dateParseException) {
      log.warn("[retention] invalid deletion start date : value={}", startDate);
      return false;
    }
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
