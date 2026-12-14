package com.romrom.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.romrom.ai.repository.mongo.AiUsageHistoryRepository;
import com.romrom.application.event.MemberWithdrawnEvent;
import com.romrom.auth.service.FirebaseAccountRemover;
import com.romrom.chat.entity.mongo.ChatMessage;
import com.romrom.chat.entity.mongo.ChatUserState;
import com.romrom.chat.entity.mongo.MessageType;
import com.romrom.chat.repository.mongo.ChatMessageRepository;
import com.romrom.chat.repository.mongo.ChatUserStateRepository;
import com.romrom.common.service.OnlinePresenceService;
import com.romrom.item.repository.mongo.LikeHistoryRepository;
import com.romrom.member.entity.mongo.LoginHistory;
import com.romrom.member.entity.mongo.WithdrawnMemberAccessLog;
import com.romrom.member.repository.mongo.LoginHistoryRepository;
import com.romrom.member.repository.mongo.WithdrawnMemberAccessLogRepository;
import com.romrom.storage.dto.StorageRequest;
import com.romrom.storage.service.StorageService;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.MongoTemplate;

/**
 * 탈퇴 커밋 후 MongoDB·Redis·파일·Firebase 정리 (#881)
 */
@ExtendWith(MockitoExtension.class)
class WithdrawnMemberExternalDataCleanerTest {

  @Mock private LoginHistoryRepository loginHistoryRepository;
  @Mock private WithdrawnMemberAccessLogRepository withdrawnMemberAccessLogRepository;
  @Mock private AiUsageHistoryRepository aiUsageHistoryRepository;
  @Mock private LikeHistoryRepository likeHistoryRepository;
  @Mock private ChatMessageRepository chatMessageRepository;
  @Mock private ChatUserStateRepository chatUserStateRepository;
  @Mock private MongoTemplate mongoTemplate;
  @Mock private OnlinePresenceService onlinePresenceService;
  @Mock private StorageService storageService;
  @Mock private FirebaseAccountRemover firebaseAccountRemover;
  @InjectMocks private WithdrawnMemberExternalDataCleaner withdrawnMemberExternalDataCleaner;

  private final UUID memberId = UUID.randomUUID();
  private final UUID opponentId = UUID.randomUUID();

  @Test
  @DisplayName("접속 기록 > 3개월 안 된 시각·IP만 분리 보관(3개월째 만료), 원본 전부 삭제")
  void keepsOnlyAccessLogsWithinThreeMonths() {
    LocalDateTime recentLoginAt = LocalDateTime.now().minusDays(10);
    LoginHistory recent = LoginHistory.builder().memberId(memberId).loginAt(recentLoginAt)
        .ipAddress("203.0.113.7").userAgent("Dart").failReason("x").build();
    LoginHistory expired = LoginHistory.builder().memberId(memberId).loginAt(LocalDateTime.now().minusMonths(4))
        .ipAddress("203.0.113.8").build();
    List<LoginHistory> loginHistories = List.of(recent, expired);
    when(loginHistoryRepository.findAllByMemberId(memberId)).thenReturn(loginHistories);

    withdrawnMemberExternalDataCleaner.onMemberWithdrawn(buildEvent(List.of()));

    @SuppressWarnings("unchecked")
    ArgumentCaptor<List<WithdrawnMemberAccessLog>> accessLogCaptor = ArgumentCaptor.forClass(List.class);
    verify(withdrawnMemberAccessLogRepository).saveAll(accessLogCaptor.capture());
    assertEquals(1, accessLogCaptor.getValue().size());
    WithdrawnMemberAccessLog accessLog = accessLogCaptor.getValue().get(0);
    assertEquals("203.0.113.7", accessLog.getIpAddress());
    assertEquals(recentLoginAt, accessLog.getLoginAt());
    assertEquals(recentLoginAt.plusMonths(3), accessLog.getExpireAt());
    verify(loginHistoryRepository).deleteAll(loginHistories);
  }

  @Test
  @DisplayName("분리 보관 저장 실패 > 원본 접속 기록 삭제 안 함, 나머지 정리는 계속")
  void keepsOriginalAccessLogsWhenCopyFails() {
    when(loginHistoryRepository.findAllByMemberId(memberId)).thenReturn(List.of(
        LoginHistory.builder().memberId(memberId).loginAt(LocalDateTime.now()).ipAddress("203.0.113.7").build()));
    doThrow(new IllegalStateException("mongo down")).when(withdrawnMemberAccessLogRepository).saveAll(any());

    withdrawnMemberExternalDataCleaner.onMemberWithdrawn(buildEvent(List.of()));

    verify(loginHistoryRepository, never()).deleteAll(any());
    verify(aiUsageHistoryRepository).deleteAllByMemberId(memberId);
    verify(likeHistoryRepository).deleteAllByMemberId(memberId);
    verify(onlinePresenceService).markOffline(memberId);
    verify(firebaseAccountRemover).remove("kakao:123", "user@example.com");
  }

  @Test
  @DisplayName("채팅: 사진·위치 메시지는 지우고, 상대가 남은 방의 글은 유지")
  void erasesMediaButKeepsTextWhileOpponentStays() {
    UUID roomId = UUID.randomUUID();
    ChatMessage text = message(roomId, "내일 봐요");
    ChatMessage photo = ChatMessage.builder().chatRoomId(roomId).senderId(memberId).content("사진")
        .type(MessageType.IMAGE).imageUrls(List.of("https://files/chat.jpg")).build();
    ChatMessage location = ChatMessage.builder().chatRoomId(roomId).senderId(memberId).content("장소")
        .type(MessageType.TEXT).latitude(37.5).longitude(127.0).build();
    when(chatMessageRepository.findAllBySenderId(memberId)).thenReturn(List.of(text, photo, location));
    when(chatUserStateRepository.findByChatRoomIdAndMemberIdNot(roomId, memberId))
        .thenReturn(java.util.Optional.of(ChatUserState.create(roomId, opponentId)));

    withdrawnMemberExternalDataCleaner.onMemberWithdrawn(buildEvent(List.of("https://files/profile.jpg")));

    assertEquals("내일 봐요", text.getContent());
    assertNull(text.getDeletedAt());
    assertTrue(photo.getImageUrls().isEmpty());
    assertNotNull(photo.getDeletedAt());
    assertNull(location.getLatitude());
    assertEquals(ChatMessage.DELETED_MESSAGE_PLACEHOLDER, location.getContent());

    ArgumentCaptor<StorageRequest> storageRequestCaptor = ArgumentCaptor.forClass(StorageRequest.class);
    verify(storageService, times(2)).deleteImages(storageRequestCaptor.capture());
    assertEquals(List.of("https://files/profile.jpg", "https://files/chat.jpg"),
        storageRequestCaptor.getAllValues().stream().flatMap(request -> request.getImageUrls().stream()).toList());
  }

  @Test
  @DisplayName("상대도 나간 방 > 내 글까지 지움")
  void erasesTextWhenNobodyRemains() {
    UUID roomId = UUID.randomUUID();
    ChatMessage text = message(roomId, "내일 봐요");
    ChatUserState removedOpponentState = ChatUserState.create(roomId, opponentId);
    removedOpponentState.removeRoom();
    when(chatMessageRepository.findAllBySenderId(memberId)).thenReturn(List.of(text));
    when(chatUserStateRepository.findByChatRoomIdAndMemberIdNot(roomId, memberId))
        .thenReturn(java.util.Optional.of(removedOpponentState));

    withdrawnMemberExternalDataCleaner.onMemberWithdrawn(buildEvent(List.of()));

    assertEquals(ChatMessage.DELETED_MESSAGE_PLACEHOLDER, text.getContent());
    assertNotNull(text.getDeletedAt());
  }

  private ChatMessage message(UUID roomId, String content) {
    return ChatMessage.builder().chatRoomId(roomId).senderId(memberId).content(content).type(MessageType.TEXT).build();
  }

  private MemberWithdrawnEvent buildEvent(List<String> fileUrls) {
    return new MemberWithdrawnEvent(memberId, "user@example.com", "kakao:123", fileUrls);
  }
}
