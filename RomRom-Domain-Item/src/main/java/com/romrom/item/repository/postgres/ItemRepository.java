package com.romrom.item.repository.postgres;

import org.springframework.transaction.annotation.Transactional;
import com.romrom.common.dto.DailyCountProjection;
import com.romrom.common.dto.GroupCountProjection;
import com.romrom.item.entity.postgres.Item;
import com.romrom.member.entity.Member;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ItemRepository extends JpaRepository<Item, UUID>, ItemRepositoryCustom, ItemSearchRepository {

  List<Item> findByMemberMemberId(UUID memberId);

  @Modifying
  @Query("update Item i set i.isDeleted = true, i.deletedDate = local datetime where i.member.memberId = :memberId and i.isDeleted = false")
  void deleteByMemberMemberId(UUID memberId);

  @Modifying
  @Query("update Item i set i.isDeleted = true, i.deletedDate = local datetime where i.itemId = :itemId and i.isDeleted = false")
  void deleteByItemId(UUID itemId);

  // 삭제 후 보관 기간이 지났는데 좌표가 남은 물품 수
  @Query("select count(i) from Item i where i.isDeleted = true and i.deletedDate < :threshold and i.location is not null")
  long countExpiredDeletedItemLocations(@Param("threshold") LocalDateTime threshold);

  // 좌표만 비움 (물품 기록은 남김, 되돌릴 수 없음)
  @Transactional
  @Modifying
  @Query("update Item i set i.location = null where i.isDeleted = true and i.deletedDate < :threshold and i.location is not null")
  int clearExpiredDeletedItemLocations(@Param("threshold") LocalDateTime threshold);

  Page<Item> findAllByMemberAndIsDeletedFalse(Member member, Pageable pageable);

  Page<Item> findAllByMemberMemberIdAndIsDeletedFalse(UUID memberId, Pageable pageable);

  Page<Item> findAllByMemberMemberIdAndIsDeletedFalseAndIsAdminHiddenFalse(UUID memberId, Pageable pageable);

  @Query("select i from Item i left join fetch i.itemImages left join fetch i.member where i.itemId = :itemId")
  Optional<Item> findByItemIdWithImagesAndMember(@Param("itemId") UUID itemId);

  @Query("select i.itemId from Item i " +
         "where i.member = :member " +
         "and i.isDeleted = false " +
         "and i.itemStatus = 'AVAILABLE'")
  List<UUID> findAllAvailableItemIdsByMember(@Param("member") Member member);

  @Query("select i from Item i join fetch i.member where i.itemId in :ids ")
  List<Item> findAllWithMemberByItemIdIn(@Param("ids") List<UUID> ids);

  @Query("select i from Item i join fetch i.member where i.itemId in :ids order by i.createdDate desc")
  List<Item> findAllWithMemberByItemIdInOrderByCreatedDateDesc(@Param("ids") List<UUID> ids);

  @Query("select i from Item i join fetch i.member where i.itemId = :id")
  Optional<Item> findByItemIdWithMember(@Param("id") UUID id);

  Page<Item> findByIsDeletedFalse(Pageable pageable);

  @Query("SELECT i FROM Item i " +
      "JOIN FETCH i.member " +    // N+1 방지위해 작성자 정보 페치 조인
      "WHERE i.itemId IN :itemIds " +
      "AND i.isDeleted = false " +
      "AND i.itemStatus = 'AVAILABLE' " +
      "AND NOT EXISTS (" +
      "    SELECT 1 FROM MemberBlock mb " +
      "    WHERE (mb.blockerMember.memberId = :myId AND mb.blockedMember.memberId = i.member.memberId) " +
      "       OR (mb.blockerMember.memberId = i.member.memberId AND mb.blockedMember.memberId = :myId)" +
      ")")
  List<Item> findByItemIdInAndIsDeletedFalse(@Param("itemIds") List<UUID> itemIds, @Param("myId") UUID myId);

  @Modifying
  @Query("UPDATE Item i SET i.isDeleted = true WHERE i.member.memberId = :memberId")
  void softDeleteAllByMemberId(@Param("memberId") UUID memberId);

  @Query("SELECT i.itemId FROM Item i WHERE i.member.memberId = :memberId AND i.isDeleted = false")
  List<UUID> findAllIdsByMemberId(@Param("memberId") UUID memberId);

  List<Item> findByMemberAndIsDeletedFalseOrderByCreatedDateDesc(Member member);

  Optional<Item> findByItemIdAndIsDeletedFalse(UUID itemId);

  // 거래 두 물품 행 잠금 (ID 순서 > 교착 방지, 같은 물품의 동시 교환 완료 직렬화, #927)
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select i from Item i where i.itemId in "
      + "(select h.takeItem.itemId from TradeRequestHistory h where h.tradeRequestHistoryId = :historyId) "
      + "or i.itemId in (select h.giveItem.itemId from TradeRequestHistory h where h.tradeRequestHistoryId = :historyId) "
      + "order by i.itemId")
  List<Item> findTradeItemsForUpdate(@Param("historyId") UUID historyId);

  // 롬업 활성화용 행 잠금 조회 (같은 물품 동시 활성화 직렬화, #819)
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select i from Item i where i.itemId = :itemId and i.isDeleted = false")
  Optional<Item> findNotDeletedItemByItemIdForUpdate(@Param("itemId") UUID itemId);

  // 만료 전 롬업 물품 존재 여부 (없으면 홈 피드 섞기 생략)
  boolean existsByPromotionExpiresAtAfterAndIsDeletedFalse(LocalDateTime now);

  // === Admin 360 View 전용 카운트/페이지 메서드 ===
  Page<Item> findByMemberMemberIdOrderByCreatedDateDesc(UUID memberId, Pageable pageable);

  long countByMemberMemberId(UUID memberId);

  // 관리자 대시보드: soft delete 제외 전체 물품 수
  long countByIsDeletedFalse();

  long countByMemberMemberIdAndIsDeletedFalse(UUID memberId);

  long countByMemberMemberIdAndIsDeletedTrue(UUID memberId);

  long countByMemberMemberIdAndItemStatusAndIsDeletedFalse(UUID memberId, com.romrom.common.constant.ItemStatus itemStatus);

  // ===== 관리자 대시보드 분석 (#827) =====

  /**
   * 날짜별 신규 물품 (등록 시점 기준, 이후 삭제 포함)
   */
  @Query(value = "SELECT TO_CHAR(created_date, 'YYYY-MM-DD') AS day, COUNT(*) AS count FROM item "
      + "WHERE created_date BETWEEN :startDateTime AND :endDateTime GROUP BY TO_CHAR(created_date, 'YYYY-MM-DD')",
      nativeQuery = true)
  List<DailyCountProjection> countDailyNewItems(
      @Param("startDateTime") LocalDateTime startDateTime, @Param("endDateTime") LocalDateTime endDateTime);

  /**
   * 카테고리 코드별 활성 물품 수 (group_key = ItemCategory 코드 문자열)
   */
  @Query(value = "SELECT CAST(item_category AS varchar) AS group_key, COUNT(*) AS count FROM item "
      + "WHERE is_deleted = false GROUP BY item_category", nativeQuery = true)
  List<GroupCountProjection> countActiveItemsGroupedByCategoryCode();

  /**
   * 진행 중 거래 없는 예약중 물품 해제 (진행 중: CHATTING(3)·TRADE_COMPLETE_REQUESTED(4) + 양쪽 물품 교환 가능·미삭제, #859)
   * TradeStatus ORDINAL 저장 > 숫자 비교, 변경 전 엔티티 상태 먼저 flush
   */
  @Modifying(flushAutomatically = true)
  @Query(value = """
      UPDATE item reserved_item SET reserved_at = NULL
      WHERE reserved_item.reserved_at IS NOT NULL
        AND NOT EXISTS (
          SELECT 1
          FROM trade_request_history active_trade
          JOIN item take_item ON take_item.item_id = active_trade.take_item_item_id
          JOIN item give_item ON give_item.item_id = active_trade.give_item_item_id
          WHERE (active_trade.take_item_item_id = reserved_item.item_id
                 OR active_trade.give_item_item_id = reserved_item.item_id)
            AND active_trade.trade_status IN (3, 4)
            AND take_item.item_status = 'AVAILABLE' AND give_item.item_status = 'AVAILABLE'
            AND take_item.is_deleted = false AND give_item.is_deleted = false
        )
      """, nativeQuery = true)
  int releaseReservationsWithoutActiveTrade();
}
