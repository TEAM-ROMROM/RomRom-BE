package com.romrom.application.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.romrom.chat.entity.postgres.ChatRoom;
import com.romrom.chat.repository.postgres.ChatRoomRepository;
import com.romrom.chat.service.ChatRoomService;
import com.romrom.common.constant.SystemConfigKeys;
import com.romrom.common.repository.AdminAuditLogRepository;
import com.romrom.common.service.SystemConfigCacheService;
import com.romrom.report.repository.ChatMessageReportRepository;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

/**
 * 보관 기간 정리: 삭제는 스위치가 켜진 항목만, 신고 처리 중인 채팅방 제외 (#884, #885)
 */
@ExtendWith(MockitoExtension.class)
class RetentionCleanupServiceTest {

  @Mock private SystemConfigCacheService systemConfigCacheService;
  @Mock private ChatRoomRepository chatRoomRepository;
  @Mock private ChatRoomService chatRoomService;
  @Mock private ChatRoomArchiveService chatRoomArchiveService;
  @Mock private ChatMessageReportRepository chatMessageReportRepository;
  @Mock private AdminAuditLogRepository adminAuditLogRepository;
  @Mock private MongoTemplate mongoTemplate;
  @InjectMocks private RetentionCleanupService retentionCleanupService;

  private final ChatRoom expiredRoom = mock(ChatRoom.class);
  private final ChatRoom reportedRoom = mock(ChatRoom.class);
  private final UUID expiredRoomId = UUID.randomUUID();
  private final UUID reportedRoomId = UUID.randomUUID();

  @BeforeEach
  void setUp() {
    lenient().when(expiredRoom.getChatRoomId()).thenReturn(expiredRoomId);
    lenient().when(reportedRoom.getChatRoomId()).thenReturn(reportedRoomId);
    when(chatRoomRepository.findCleanupTargets(any())).thenReturn(List.of(expiredRoom, reportedRoom));
    when(chatMessageReportRepository.findChatRoomIdsByStatusIn(anySet())).thenReturn(Set.of(reportedRoomId));
    lenient().when(mongoTemplate.count(any(Query.class), any(Class.class))).thenReturn(3L);
    lenient().when(adminAuditLogRepository.countByCreatedDateBefore(any())).thenReturn(3L);
    lenient().when(systemConfigCacheService.getOrDefault(any(), any())).thenReturn("false");
  }

  @Test
  @DisplayName("스위치가 모두 꺼져 있으면 아무것도 지우지 않는다")
  void 스위치_꺼짐이면_삭제_없음() {
    retentionCleanupService.cleanupExpiredRecords();

    verify(chatRoomService, never()).physicalDelete(any());
    verify(mongoTemplate, never()).remove(any(Query.class), any(Class.class));
    verify(adminAuditLogRepository, never()).deleteCreatedBefore(any());
  }

  @Test
  @DisplayName("채팅방 스위치를 켜도 신고 처리 중인 방은 남긴다")
  void 신고된_채팅방은_남긴다() {
    when(systemConfigCacheService.getOrDefault(SystemConfigKeys.RETENTION_CHAT_ROOM_ENABLED, "false"))
        .thenReturn("true");

    retentionCleanupService.cleanupExpiredRecords();

    verify(chatRoomService).physicalDelete(expiredRoomId);
    verify(chatRoomService, never()).physicalDelete(reportedRoomId);
  }
}
