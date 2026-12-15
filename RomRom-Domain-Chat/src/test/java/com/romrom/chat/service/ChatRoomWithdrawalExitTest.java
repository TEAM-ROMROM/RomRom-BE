package com.romrom.chat.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.romrom.chat.entity.mongo.ChatUserState;
import com.romrom.chat.entity.postgres.ChatRoom;
import com.romrom.chat.repository.mongo.ChatUserStateRepository;
import com.romrom.chat.repository.postgres.ChatRoomRepository;
import com.romrom.common.constant.AccountStatus;
import com.romrom.common.event.WithdrawnMemberRoomAbandonedEvent;
import com.romrom.item.entity.postgres.TradeRequestHistory;
import com.romrom.item.repository.postgres.TradeRequestHistoryRepository;
import com.romrom.member.entity.Member;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.context.ApplicationEventPublisher;

/**
 * 탈퇴와 관련된 채팅방 나가기 (#881)
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ChatRoomWithdrawalExitTest {

  @Mock private TradeRequestHistoryRepository tradeRequestHistoryRepository;
  @Mock private ChatRoomRepository chatRoomRepository;
  @Mock private ChatUserStateRepository chatUserStateRepository;
  @Mock private ChatMessageService chatMessageService;
  @Mock private ApplicationEventPublisher eventPublisher;
  @InjectMocks private ChatRoomService chatRoomService;

  private final UUID leaverId = UUID.randomUUID();

  @Test
  @DisplayName("탈퇴 회원의 방에서 남은 회원이 나감 > 탈퇴 회원 메시지 파기 요청")
  void requestsErasureWhenRemainingMemberLeaves() {
    UUID remainingId = UUID.randomUUID();
    ChatRoom room = givenRoom(remainingId, AccountStatus.ACTIVE_ACCOUNT, leaverId, AccountStatus.DELETE_ACCOUNT);
    ChatUserState leaverState = ChatUserState.create(room.getChatRoomId(), leaverId);
    leaverState.removeRoom();
    when(chatRoomRepository.findAllByTradeSender_MemberIdOrTradeReceiver_MemberId(remainingId, remainingId))
        .thenReturn(List.of(room));
    when(chatUserStateRepository.markRemovedIfNotRemoved(room.getChatRoomId(), remainingId))
        .thenReturn(ChatUserState.create(room.getChatRoomId(), remainingId));
    when(chatUserStateRepository.findByChatRoomIdAndMemberIdNot(room.getChatRoomId(), remainingId))
        .thenReturn(Optional.of(leaverState));

    chatRoomService.deleteAllChatRoomsByMemberId(remainingId);

    verify(eventPublisher).publishEvent(new WithdrawnMemberRoomAbandonedEvent(leaverId));
  }

  @Test
  @DisplayName("상대 채팅 상태가 없는 방 > 실패하지 않고 방 정리")
  void closesRoomWithoutOpponentState() {
    UUID opponentId = UUID.randomUUID();
    ChatRoom room = givenRoom(leaverId, AccountStatus.DELETE_ACCOUNT, opponentId, AccountStatus.ACTIVE_ACCOUNT);
    when(chatRoomRepository.findAllByTradeSender_MemberIdOrTradeReceiver_MemberId(leaverId, leaverId))
        .thenReturn(List.of(room));
    when(chatUserStateRepository.markRemovedIfNotRemoved(room.getChatRoomId(), leaverId))
        .thenReturn(ChatUserState.create(room.getChatRoomId(), leaverId));
    when(chatUserStateRepository.findByChatRoomIdAndMemberIdNot(room.getChatRoomId(), leaverId))
        .thenReturn(Optional.empty());

    chatRoomService.deleteAllChatRoomsByMemberId(leaverId);

    verify(chatRoomRepository).save(any(ChatRoom.class));
    org.junit.jupiter.api.Assertions.assertNotNull(room.getDeletedAt());
  }

  private ChatRoom givenRoom(UUID senderId, AccountStatus senderStatus, UUID receiverId, AccountStatus receiverStatus) {
    TradeRequestHistory tradeRequestHistory = TradeRequestHistory.builder()
        .tradeRequestHistoryId(UUID.randomUUID()).build();
    ChatRoom room = ChatRoom.builder()
        .chatRoomId(UUID.randomUUID())
        .tradeSender(Member.builder().memberId(senderId).accountStatus(senderStatus).build())
        .tradeReceiver(Member.builder().memberId(receiverId).accountStatus(receiverStatus).build())
        .tradeRequestHistory(tradeRequestHistory)
        .build();
    when(tradeRequestHistoryRepository.findById(tradeRequestHistory.getTradeRequestHistoryId()))
        .thenReturn(Optional.of(tradeRequestHistory));
    return room;
  }
}
