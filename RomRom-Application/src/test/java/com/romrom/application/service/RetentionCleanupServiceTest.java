package com.romrom.application.service;

import static org.assertj.core.api.Assertions.assertThat;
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
import com.romrom.common.constant.ServiceTimeZone;
import com.romrom.common.constant.SystemConfigKeys;
import com.romrom.common.repository.AdminAuditLogRepository;
import com.romrom.common.service.SystemConfigCacheService;
import com.romrom.report.repository.ChatMessageReportRepository;
import com.romrom.item.dto.ItemRequest;
import com.romrom.item.entity.postgres.Item;
import com.romrom.item.repository.postgres.ItemRepository;
import com.romrom.item.service.ItemService;
import com.romrom.member.entity.Member;
import java.lang.reflect.Constructor;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.test.util.ReflectionTestUtils;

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
    lenient().when(chatRoomRepository.findCleanupTargets(any())).thenReturn(List.of(expiredRoom, reportedRoom));
    lenient().when(chatMessageReportRepository.findChatRoomIdsByStatusIn(anySet())).thenReturn(Set.of(reportedRoomId));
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

  // 하루 전·값 없음·형식 오류 > 삭제 없음
  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {"tomorrow", "2027/01/22", "2027-13-01"})
  @DisplayName("삭제 시작일 전이거나 값이 없거나 틀리면 스위치를 켜도 지우지 않는다")
  void 시작일_전에는_삭제_없음(String startDate) {
    String configured = "tomorrow".equals(startDate) ? today().plusDays(1).toString() : startDate;
    when(systemConfigCacheService.get(SystemConfigKeys.RETENTION_DELETION_START_DATE)).thenReturn(configured);
    // 시작일 전이면 스위치를 읽지 않으므로 lenient
    lenient().when(systemConfigCacheService.getOrDefault(any(), any())).thenReturn("true");

    retentionCleanupService.cleanupExpiredRecords();

    verify(chatRoomService, never()).physicalDelete(any());
    verify(mongoTemplate, never()).remove(any(Query.class), any(Class.class));
    verify(mongoTemplate, never()).updateMulti(any(Query.class), any(Update.class), any(Class.class));
    verify(adminAuditLogRepository, never()).deleteCreatedBefore(any());
  }

  @Test
  @DisplayName("회원 삭제와 관리자 삭제는 삭제 시각을 남기고, 살아 있는 물품에는 없다")
  void 삭제_경로마다_삭제_시각을_남긴다() {
    Member owner = Member.builder().memberId(UUID.randomUUID()).build();
    Item itemDeletedByOwner = Item.builder().itemId(UUID.randomUUID()).member(owner).build();
    Item itemDeletedByAdmin = Item.builder().itemId(UUID.randomUUID()).member(owner).build();
    assertThat(itemDeletedByOwner.getDeletedDate()).isNull();

    ItemService itemService = createWithMockedDependencies(ItemService.class);
    when(itemRepositoryOf(itemService).findByItemIdAndIsDeletedFalse(itemDeletedByOwner.getItemId())).thenReturn(Optional.of(itemDeletedByOwner));
    ItemRequest deleteRequest = new ItemRequest();
    deleteRequest.setMember(owner);
    deleteRequest.setItemId(itemDeletedByOwner.getItemId());
    itemService.deleteItem(deleteRequest);
    assertThat(itemDeletedByOwner.getDeletedDate()).isNotNull();

    AdminItemDeletionService adminItemDeletionService = createWithMockedDependencies(AdminItemDeletionService.class);
    when(itemRepositoryOf(adminItemDeletionService).findById(itemDeletedByAdmin.getItemId()))
        .thenReturn(Optional.of(itemDeletedByAdmin));
    adminItemDeletionService.deleteItemByAdmin(itemDeletedByAdmin.getItemId(), null, null);
    assertThat(itemDeletedByAdmin.getDeletedDate()).isNotNull();

    // 다시 삭제해도 처음 시각 유지, 되살리면 비움
    LocalDateTime firstDeletedDate = itemDeletedByAdmin.getDeletedDate();
    itemDeletedByAdmin.setIsDeleted(true);
    assertThat(itemDeletedByAdmin.getDeletedDate()).isEqualTo(firstDeletedDate);
    itemDeletedByAdmin.setIsDeleted(false);
    assertThat(itemDeletedByAdmin.getDeletedDate()).isNull();
  }

  @Test
  @DisplayName("탈퇴 일괄 삭제 쿼리도 삭제 시각을 남긴다")
  void 일괄_삭제_쿼리도_삭제_시각을_남긴다() throws Exception {
    String bulkDeleteQuery = ItemRepository.class.getMethod("softDeleteAllByMemberId", UUID.class)
        .getAnnotation(org.springframework.data.jpa.repository.Query.class).value();

    assertThat(bulkDeleteQuery).contains("i.deletedDate = local datetime", "i.isDeleted = false");
  }

  private static <T> T createWithMockedDependencies(Class<T> serviceType) {
    Constructor<?> constructor = serviceType.getDeclaredConstructors()[0];
    Object[] mockedDependencies = Arrays.stream(constructor.getParameterTypes()).map(Mockito::mock).toArray();
    try {
      return serviceType.cast(constructor.newInstance(mockedDependencies));
    } catch (ReflectiveOperationException constructionException) {
      throw new IllegalStateException(constructionException);
    }
  }

  private static ItemRepository itemRepositoryOf(Object service) {
    return (ItemRepository) ReflectionTestUtils.getField(service, "itemRepository");
  }

  private static LocalDate today() {
    return LocalDate.now(ServiceTimeZone.KST_ZONE_ID);
  }

  @Test
  @DisplayName("채팅방 스위치를 켜도 신고 처리 중인 방은 남긴다")
  void 신고된_채팅방은_남긴다() {
    // 삭제 시작일 당일부터 지움
    when(systemConfigCacheService.get(SystemConfigKeys.RETENTION_DELETION_START_DATE))
        .thenReturn(today().toString());
    when(systemConfigCacheService.getOrDefault(SystemConfigKeys.RETENTION_CHAT_ROOM_ENABLED, "false"))
        .thenReturn("true");

    retentionCleanupService.cleanupExpiredRecords();

    verify(chatRoomService).physicalDelete(expiredRoomId);
    verify(chatRoomService, never()).physicalDelete(reportedRoomId);
  }
}
