package com.romrom.item.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.romrom.common.exception.CustomException;
import com.romrom.common.exception.ErrorCode;
import com.romrom.item.dto.TradeRequest;
import com.romrom.item.entity.postgres.Item;
import com.romrom.item.entity.postgres.TradeRequestHistory;
import com.romrom.item.repository.postgres.TradeRequestHistoryRepository;
import com.romrom.member.entity.Member;
import com.romrom.member.service.MemberBlockService;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 거래 요청 상세: 당사자만
@ExtendWith(MockitoExtension.class)
class TradeRequestServiceDetailAccessTest {

  @Mock private TradeRequestHistoryRepository tradeRequestHistoryRepository;
  @Mock private MemberBlockService memberBlockService;
  @InjectMocks private TradeRequestService tradeRequestService;

  private final Member requester = member();
  private final Member receiver = member();
  private final TradeRequestHistory history = TradeRequestHistory.builder()
      .tradeRequestHistoryId(UUID.randomUUID())
      .giveItem(Item.builder().member(requester).build())
      .takeItem(Item.builder().member(receiver).build())
      .build();

  @Test
  void strangerCannotReadTheRequest() {
    givenHistory();

    assertThatThrownBy(() -> tradeRequestService.getTradeRequest(requestBy(member())))
        .isInstanceOf(CustomException.class)
        .extracting("errorCode").isEqualTo(ErrorCode.TRADE_ACCESS_FORBIDDEN);
  }

  @Test
  void bothParticipantsCanReadTheRequest() {
    givenHistory();

    assertThat(tradeRequestService.getTradeRequest(requestBy(requester)).getTradeRequestHistory()).isSameAs(history);
    assertThat(tradeRequestService.getTradeRequest(requestBy(receiver)).getTradeRequestHistory()).isSameAs(history);
  }

  private void givenHistory() {
    when(tradeRequestHistoryRepository.findByTradeRequestHistoryIdWithItems(history.getTradeRequestHistoryId()))
        .thenReturn(Optional.of(history));
  }

  private TradeRequest requestBy(Member member) {
    return TradeRequest.builder()
        .member(member)
        .tradeRequestHistoryId(history.getTradeRequestHistoryId())
        .build();
  }

  private Member member() {
    return Member.builder().memberId(UUID.randomUUID()).build();
  }
}
