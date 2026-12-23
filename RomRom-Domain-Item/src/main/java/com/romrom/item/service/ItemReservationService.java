package com.romrom.item.service;

import com.romrom.item.entity.postgres.Item;
import com.romrom.item.entity.postgres.TradeRequestHistory;
import com.romrom.item.repository.postgres.ItemRepository;
import com.romrom.item.repository.postgres.TradeRequestHistoryRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 물품 예약중 관리: 진행 중 거래 없는 예약 해제, 교환 완료 후 남은 대기 요청 정리 (#859)
 * 예약 시작은 TradeRequestHistory.startChatting(), 해제는 거래 종료 지점 + 주기 정리 스케줄러
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ItemReservationService {

  private final ItemRepository itemRepository;
  private final TradeRequestHistoryRepository tradeRequestHistoryRepository;

  @PersistenceContext
  private EntityManager entityManager;

  /**
   * 진행 중 거래(채팅중·교환완료요청중)가 남지 않은 물품의 예약 해제
   */
  @Transactional
  public int releaseReservationsWithoutActiveTrade() {
    int releasedItemCount = itemRepository.releaseReservationsWithoutActiveTrade();
    if (releasedItemCount > 0) {
      log.info("[item reservation] released : count={}", releasedItemCount);
    }
    return releasedItemCount;
  }

  /**
   * 거래 상태 변경 전 행 잠금: 관련 거래 > 두 물품 (모든 경로가 이 순서, #927)
   * 잠금 전에 읽혀 있던 거래는 최신 상태로 다시 읽음
   */
  @Transactional
  public void lockTrade(UUID tradeRequestHistoryId) {
    tradeRequestHistoryRepository.findRelatedTradesForUpdate(tradeRequestHistoryId);
    itemRepository.findTradeItemsForUpdate(tradeRequestHistoryId);
    tradeRequestHistoryRepository.findById(tradeRequestHistoryId).ifPresent(entityManager::refresh);
  }

  /**
   * 물품 삭제 전 행 잠금: 관련 거래 > 물품, 물품은 최신 상태로 다시 읽음 (동시 교환 완료 덮어쓰기 방지)
   */
  @Transactional
  public void lockItemForRemoval(Item item) {
    tradeRequestHistoryRepository.findAllByItemIdForUpdate(item.getItemId());
    entityManager.refresh(item, LockModeType.PESSIMISTIC_WRITE);
  }

  /**
   * 교환 완료 후 정리: 두 물품의 남은 대기 요청 CANCELED > 예약 해제
   * 알림은 기존 알림 타입 중 맞는 것이 없어 보내지 않음
   */
  @Transactional
  public void cleanUpAfterTradeCompleted(TradeRequestHistory completedTradeRequestHistory) {
    List<UUID> exchangedItemIds = List.of(
        completedTradeRequestHistory.getTakeItem().getItemId(),
        completedTradeRequestHistory.getGiveItem().getItemId());
    int canceledPendingRequestCount = tradeRequestHistoryRepository.cancelAllPendingByItemIds(exchangedItemIds);
    log.info("[trade complete] pending requests canceled : tradeRequestHistoryId={}, count={}",
        completedTradeRequestHistory.getTradeRequestHistoryId(), canceledPendingRequestCount);
    releaseReservationsWithoutActiveTrade();
  }
}
