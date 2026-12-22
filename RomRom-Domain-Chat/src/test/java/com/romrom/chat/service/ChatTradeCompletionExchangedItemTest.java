package com.romrom.chat.service;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.romrom.auth.dto.CustomUserDetails;
import com.romrom.chat.dto.ChatRoomRequest;
import com.romrom.chat.entity.mongo.ChatUserState;
import com.romrom.chat.entity.postgres.ChatRoom;
import com.romrom.chat.repository.mongo.ChatMessageRepository;
import com.romrom.chat.repository.mongo.ChatUserStateRepository;
import com.romrom.chat.repository.postgres.ChatRoomRepository;
import com.romrom.common.constant.ItemStatus;
import com.romrom.common.constant.TradeStatus;
import com.romrom.common.exception.CustomException;
import com.romrom.common.exception.ErrorCode;
import com.romrom.item.entity.postgres.Item;
import com.romrom.item.entity.postgres.TradeRequestHistory;
import com.romrom.item.repository.postgres.TradeRequestHistoryRepository;
import com.romrom.item.service.ItemReservationService;
import com.romrom.member.entity.Member;
import com.romrom.member.service.MemberBlockService;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

// 다른 거래로 이미 교환 완료된 물품은 완료 요청 거부 (#898)
@ExtendWith(MockitoExtension.class)
class ChatTradeCompletionExchangedItemTest {

  @Mock private ChatRoomRepository chatRoomRepository;
  @Mock private ChatUserStateRepository chatUserStateRepository;
  @Mock private ChatMessageRepository chatMessageRepository;
  @Mock private TradeRequestHistoryRepository tradeRequestHistoryRepository;
  @Mock private ChatMessageService chatMessageService;
  @Mock private MemberBlockService memberBlockService;
  @Mock private ApplicationEventPublisher eventPublisher;
  @Mock private ItemReservationService itemReservationService;

  @InjectMocks private ChatTradeCompletionService chatTradeCompletionService;

  @Test
  void requestIsRejectedWhenItemWasExchangedByAnotherTrade() {
    Member actor = Member.builder().memberId(UUID.randomUUID()).build();
    Member opponent = Member.builder().memberId(UUID.randomUUID()).build();
    Item takeItem = Item.builder().itemId(UUID.randomUUID()).itemStatus(ItemStatus.EXCHANGED).build();
    Item giveItem = Item.builder().itemId(UUID.randomUUID()).itemStatus(ItemStatus.AVAILABLE).build();
    TradeRequestHistory history = TradeRequestHistory.builder()
        .tradeRequestHistoryId(UUID.randomUUID())
        .takeItem(takeItem)
        .giveItem(giveItem)
        .tradeStatus(TradeStatus.CHATTING)
        .build();
    ChatRoom room = ChatRoom.builder()
        .chatRoomId(UUID.randomUUID())
        .tradeSender(actor)
        .tradeReceiver(opponent)
        .tradeRequestHistory(history)
        .build();
    when(chatRoomRepository.findByChatRoomIdWithSenderAndReceiver(room.getChatRoomId())).thenReturn(Optional.of(room));
    when(chatUserStateRepository.findByChatRoomIdAndMemberId(room.getChatRoomId(), opponent.getMemberId()))
        .thenReturn(Optional.of(ChatUserState.builder().build()));
    when(tradeRequestHistoryRepository.findByTradeRequestHistoryIdWithItems(history.getTradeRequestHistoryId()))
        .thenReturn(Optional.of(history));
    when(tradeRequestHistoryRepository.existsOtherTradedByItemId(takeItem.getItemId(), history.getTradeRequestHistoryId()))
        .thenReturn(true);

    ChatRoomRequest request = ChatRoomRequest.builder()
        .member(actor)
        .chatRoomId(room.getChatRoomId())
        .build();
    CustomException exception = Assertions.assertThrows(CustomException.class,
        () -> chatTradeCompletionService.requestTradeCompletion(request));

    Assertions.assertEquals(ErrorCode.TRADE_COMPLETION_REQUEST_NOT_ALLOWED, exception.getErrorCode());
    verifyNoInteractions(chatMessageService);
  }
}
