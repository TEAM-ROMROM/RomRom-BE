package com.romrom.chat.repository.postgres;

import com.romrom.chat.entity.postgres.ChatRoom;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.romrom.member.entity.Member;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ChatRoomRepository extends JpaRepository<ChatRoom, UUID> {
  // STOMP 구독 권한: 채팅방 참가자 여부
  @Query("SELECT COUNT(c) > 0 FROM ChatRoom c WHERE c.chatRoomId = :chatRoomId "
      + "AND (c.tradeReceiver.memberId = :memberId OR c.tradeSender.memberId = :memberId)")
  boolean isParticipant(@Param("chatRoomId") UUID chatRoomId, @Param("memberId") UUID memberId);

  @Query("SELECT c FROM ChatRoom c " +
      "JOIN FETCH c.tradeReceiver JOIN FETCH c.tradeSender JOIN FETCH c.tradeRequestHistory " +
      "WHERE c.tradeRequestHistory.tradeRequestHistoryId = :tradeRequestHistoryId")
  Optional<ChatRoom> findByTradeRequestHistoryId(UUID tradeRequestHistoryId);

  // 거래 이력 여러 건의 채팅방 일괄 조회 (이력별 단건 조회 N+1 방지)
  @Query("SELECT c FROM ChatRoom c " +
      "JOIN FETCH c.tradeReceiver JOIN FETCH c.tradeSender JOIN FETCH c.tradeRequestHistory " +
      "WHERE c.tradeRequestHistory.tradeRequestHistoryId IN :tradeRequestHistoryIds")
  List<ChatRoom> findAllByTradeRequestHistoryIds(@Param("tradeRequestHistoryIds") Collection<UUID> tradeRequestHistoryIds);

  @Query("SELECT c FROM ChatRoom c JOIN FETCH c.tradeSender JOIN FETCH c.tradeReceiver JOIN FETCH c.tradeRequestHistory WHERE c.chatRoomId = :chatRoomId")
  Optional<ChatRoom> findByChatRoomIdWithSenderAndReceiver(UUID chatRoomId);


  // 본인이 속한 채팅방 목록 조회 (soft-delete된 방은 제외)
  @Query(value = "SELECT c FROM ChatRoom c " +
      "JOIN FETCH c.tradeReceiver JOIN FETCH c.tradeSender " +
      "JOIN FETCH c.tradeRequestHistory trh " +
      "JOIN FETCH trh.takeItem " +
      "JOIN FETCH trh.giveItem " +
      "WHERE (c.tradeReceiver = :tradeReceiver OR c.tradeSender = :tradeSender) " +
      "AND c.deletedAt IS NULL",
      countQuery = "SELECT count(c) FROM ChatRoom c " +
          "WHERE (c.tradeReceiver = :tradeReceiver OR c.tradeSender = :tradeSender) " +
          "AND c.deletedAt IS NULL")
  Page<ChatRoom> findByTradeReceiverOrTradeSender(Member tradeReceiver, Member tradeSender, Pageable pageable);

  // 특정 물품이 포함된 채팅방 조회 (본인이 참여한 채팅방만, soft-delete된 방은 제외)
  @Query(value = "SELECT c FROM ChatRoom c " +
      "JOIN FETCH c.tradeReceiver JOIN FETCH c.tradeSender " +
      "JOIN FETCH c.tradeRequestHistory trh " +
      "JOIN FETCH trh.takeItem " +
      "JOIN FETCH trh.giveItem " +
      "WHERE (c.tradeReceiver = :member OR c.tradeSender = :member) " +
      "AND (trh.takeItem.itemId = :itemId OR trh.giveItem.itemId = :itemId) " +
      "AND c.deletedAt IS NULL",
      countQuery = "SELECT count(c) FROM ChatRoom c " +
          "JOIN c.tradeRequestHistory trh " +
          "WHERE (c.tradeReceiver = :member OR c.tradeSender = :member) " +
          "AND (trh.takeItem.itemId = :itemId OR trh.giveItem.itemId = :itemId) " +
          "AND c.deletedAt IS NULL")
  Page<ChatRoom> findByMemberAndItemId(@Param("member") Member member, @Param("itemId") UUID itemId, Pageable pageable);

  @Query("SELECT c.chatRoomId FROM ChatRoom c WHERE c.tradeReceiver.memberId = :id OR c.tradeSender.memberId = :id")
  List<UUID> findAllIdsByMemberId(@Param("id") UUID memberId);

  @Query("SELECT c FROM ChatRoom c WHERE c.tradeSender.memberId = :tradeSenderMemberId OR c.tradeReceiver.memberId = :tradeReceiverMemberId")
  List<ChatRoom> findAllByTradeSender_MemberIdOrTradeReceiver_MemberId(@Param("tradeSenderMemberId") UUID tradeSenderMemberId, @Param("tradeReceiverMemberId") UUID tradeReceiverMemberId);

  // 관리자: soft-delete된(청소 대기) 방 목록 페이지 조회
  @Query(value = "SELECT c FROM ChatRoom c " +
      "JOIN FETCH c.tradeReceiver JOIN FETCH c.tradeSender JOIN FETCH c.tradeRequestHistory " +
      "WHERE c.deletedAt IS NOT NULL",
      countQuery = "SELECT count(c) FROM ChatRoom c WHERE c.deletedAt IS NOT NULL")
  Page<ChatRoom> findByDeletedAtIsNotNull(Pageable pageable);

  // 배치: 유예 기간(deletedAt < threshold) 지난 청소 대상 방 조회
  @Query("SELECT c FROM ChatRoom c " +
      "JOIN FETCH c.tradeReceiver JOIN FETCH c.tradeSender JOIN FETCH c.tradeRequestHistory " +
      "WHERE c.deletedAt IS NOT NULL AND c.deletedAt < :threshold")
  List<ChatRoom> findCleanupTargets(@Param("threshold") LocalDateTime threshold);

  // === Admin 360 View 전용 ===
  @Query(value = "SELECT c FROM ChatRoom c " +
      "JOIN FETCH c.tradeReceiver JOIN FETCH c.tradeSender " +
      "JOIN FETCH c.tradeRequestHistory trh " +
      "JOIN FETCH trh.takeItem JOIN FETCH trh.giveItem " +
      "WHERE c.tradeReceiver.memberId = :memberId OR c.tradeSender.memberId = :memberId",
      countQuery = "SELECT count(c) FROM ChatRoom c " +
          "WHERE c.tradeReceiver.memberId = :memberId OR c.tradeSender.memberId = :memberId")
  Page<ChatRoom> findByMemberIdEitherSide(@Param("memberId") UUID memberId, Pageable pageable);

  @Query("SELECT count(c) FROM ChatRoom c " +
      "WHERE c.tradeReceiver.memberId = :memberId OR c.tradeSender.memberId = :memberId")
  long countByMemberIdEitherSide(@Param("memberId") UUID memberId);

  @Query("SELECT count(c) FROM ChatRoom c " +
      "WHERE (c.tradeReceiver.memberId = :memberId OR c.tradeSender.memberId = :memberId) " +
      "AND c.tradeRequestHistory.tradeStatus IN (" +
      "    com.romrom.common.constant.TradeStatus.PENDING, " +
      "    com.romrom.common.constant.TradeStatus.CHATTING, " +
      "    com.romrom.common.constant.TradeStatus.TRADE_COMPLETE_REQUESTED)")
  long countActiveByMemberIdEitherSide(@Param("memberId") UUID memberId);

  // 관리자: 채팅방 목록 (상태 3개: ALL 전체, ACTIVE 진행 중, DELETED 삭제 대기 / 참여자 닉네임·물품명 검색, 빈 문자열이면 전체)
  @Query(value = "SELECT c FROM ChatRoom c " +
      "JOIN FETCH c.tradeReceiver receiver JOIN FETCH c.tradeSender sender " +
      "JOIN FETCH c.tradeRequestHistory trh JOIN FETCH trh.takeItem takeItem JOIN FETCH trh.giveItem giveItem " +
      "WHERE (:chatRoomState = 'ALL' OR (:chatRoomState = 'ACTIVE' AND c.deletedAt IS NULL) " +
      "    OR (:chatRoomState = 'DELETED' AND c.deletedAt IS NOT NULL)) " +
      "AND (LOWER(receiver.nickname) LIKE LOWER(CONCAT('%', :keyword, '%')) " +
      "    OR LOWER(sender.nickname) LIKE LOWER(CONCAT('%', :keyword, '%')) " +
      "    OR LOWER(takeItem.itemName) LIKE LOWER(CONCAT('%', :keyword, '%')) " +
      "    OR LOWER(giveItem.itemName) LIKE LOWER(CONCAT('%', :keyword, '%')))",
      countQuery = "SELECT count(c) FROM ChatRoom c " +
          "JOIN c.tradeReceiver receiver JOIN c.tradeSender sender " +
          "JOIN c.tradeRequestHistory trh JOIN trh.takeItem takeItem JOIN trh.giveItem giveItem " +
          "WHERE (:chatRoomState = 'ALL' OR (:chatRoomState = 'ACTIVE' AND c.deletedAt IS NULL) " +
          "    OR (:chatRoomState = 'DELETED' AND c.deletedAt IS NOT NULL)) " +
          "AND (LOWER(receiver.nickname) LIKE LOWER(CONCAT('%', :keyword, '%')) " +
          "    OR LOWER(sender.nickname) LIKE LOWER(CONCAT('%', :keyword, '%')) " +
          "    OR LOWER(takeItem.itemName) LIKE LOWER(CONCAT('%', :keyword, '%')) " +
          "    OR LOWER(giveItem.itemName) LIKE LOWER(CONCAT('%', :keyword, '%')))")
  Page<ChatRoom> searchForAdmin(@Param("chatRoomState") String chatRoomState, @Param("keyword") String keyword, Pageable pageable);
}
