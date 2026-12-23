package com.romrom.item.repository.postgres;

import com.romrom.common.constant.TradeStatus;
import com.romrom.common.dto.DailyCountProjection;
import com.romrom.item.entity.postgres.Item;
import com.romrom.item.entity.postgres.TradeRequestHistory;

import java.time.LocalDateTime;
import java.util.Collection;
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


public interface TradeRequestHistoryRepository extends JpaRepository<TradeRequestHistory, UUID> {

  @Query(value = """
      SELECT EXISTS (
          SELECT 1
          FROM trade_request_history t
          WHERE t.trade_status IN (0, 1, 3, 4)
            AND LEAST(t.take_item_item_id, t.give_item_item_id) =
                LEAST(CAST(:takeItemId AS uuid), CAST(:giveItemId AS uuid))
            AND GREATEST(t.take_item_item_id, t.give_item_item_id) =
                GREATEST(CAST(:takeItemId AS uuid), CAST(:giveItemId AS uuid))
      )
      """, nativeQuery = true)
  boolean existsTradeRequestBetweenItems(@Param("takeItemId") UUID takeItemId, @Param("giveItemId") UUID giveItemId);

  // 상태 변경 전 행 잠금: 동시 수락·취소·거절의 덮어쓰기 방지 (다른 조회보다 먼저 호출)
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT trh FROM TradeRequestHistory trh WHERE trh.tradeRequestHistoryId = :historyId")
  Optional<TradeRequestHistory> findForStatusChange(@Param("historyId") UUID historyId);

  // 이 거래의 두 물품이 걸린 거래 전체 행 잠금 (ID 순서 > 교착 방지, #927)
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select h from TradeRequestHistory h where "
      + "h.takeItem.itemId in (select t.takeItem.itemId from TradeRequestHistory t where t.tradeRequestHistoryId = :historyId) "
      + "or h.takeItem.itemId in (select t.giveItem.itemId from TradeRequestHistory t where t.tradeRequestHistoryId = :historyId) "
      + "or h.giveItem.itemId in (select t.takeItem.itemId from TradeRequestHistory t where t.tradeRequestHistoryId = :historyId) "
      + "or h.giveItem.itemId in (select t.giveItem.itemId from TradeRequestHistory t where t.tradeRequestHistoryId = :historyId) "
      + "order by h.tradeRequestHistoryId")
  List<TradeRequestHistory> findRelatedTradesForUpdate(@Param("historyId") UUID historyId);

  // 물품 삭제 전: 이 물품이 걸린 거래 전체 행 잠금 (ID 순서, #927)
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select h from TradeRequestHistory h where h.takeItem.itemId = :itemId or h.giveItem.itemId = :itemId "
      + "order by h.tradeRequestHistoryId")
  List<TradeRequestHistory> findAllByItemIdForUpdate(@Param("itemId") UUID itemId);

  Optional<TradeRequestHistory> findByTakeItemAndGiveItem(Item takeItem, Item giveItem);

  // 요청받은 내역 조회 (차단 필터링, 거절 건 제외)
  @Query(
    value = "SELECT trh FROM TradeRequestHistory trh " +
      "JOIN FETCH trh.takeItem ti " +
      "JOIN FETCH trh.giveItem gi " +
      "WHERE trh.takeItem = :takeItem " +
      "AND trh.takeItem.itemStatus = com.romrom.common.constant.ItemStatus.AVAILABLE " +
      "AND gi.isDeleted = false " +
      "AND gi.itemStatus = com.romrom.common.constant.ItemStatus.AVAILABLE " +
      "AND trh.tradeStatus <> com.romrom.common.constant.TradeStatus.CANCELED " +
      "AND trh.tradeStatus <> com.romrom.common.constant.TradeStatus.REJECTED " +
      "AND NOT EXISTS (" +
      "    SELECT 1 FROM MemberBlock mb " +
      "    WHERE (mb.blockerMember = trh.takeItem.member AND mb.blockedMember = trh.giveItem.member) " +
      "       OR (mb.blockerMember = trh.giveItem.member AND mb.blockedMember = trh.takeItem.member)" +
      ")")
  Page<TradeRequestHistory> findByTakeItem(@Param("takeItem") Item takeItem, Pageable pageable);

  // 요청받은 내역 전체 조회 (AI 추천 정렬용 - 페이징/정렬 없이 전체 로드)
  @Query(
    value = "SELECT trh FROM TradeRequestHistory trh " +
      "JOIN FETCH trh.takeItem ti " +
      "JOIN FETCH trh.giveItem gi " +
      "WHERE trh.takeItem = :takeItem " +
      "AND trh.takeItem.itemStatus = com.romrom.common.constant.ItemStatus.AVAILABLE " +
      "AND gi.isDeleted = false " +
      "AND gi.itemStatus = com.romrom.common.constant.ItemStatus.AVAILABLE " +
      "AND trh.tradeStatus <> com.romrom.common.constant.TradeStatus.CANCELED " +
      "AND trh.tradeStatus <> com.romrom.common.constant.TradeStatus.REJECTED " +
      "AND NOT EXISTS (" +
      "    SELECT 1 FROM MemberBlock mb " +
      "    WHERE (mb.blockerMember = trh.takeItem.member AND mb.blockedMember = trh.giveItem.member) " +
      "       OR (mb.blockerMember = trh.giveItem.member AND mb.blockedMember = trh.takeItem.member)" +
      ")")
  List<TradeRequestHistory> findAllByTakeItem(@Param("takeItem") Item takeItem);

  Page<TradeRequestHistory> findByGiveItemAndTradeStatus(Item giveItem, TradeStatus tradeStatus, Pageable pageable);

  // 요청한 내역 조회 (차단 필터링, 거절 건은 shouldIncludeRejected=true일 때만)
  @Query("SELECT trh FROM TradeRequestHistory trh " +
      "JOIN FETCH trh.takeItem ti " +
      "JOIN FETCH trh.giveItem gi " +
      "WHERE trh.giveItem = :giveItem " +
      "AND trh.giveItem.itemStatus = com.romrom.common.constant.ItemStatus.AVAILABLE " +
      "AND trh.tradeStatus <> com.romrom.common.constant.TradeStatus.CANCELED " +
      "AND (:shouldIncludeRejected = true OR trh.tradeStatus <> com.romrom.common.constant.TradeStatus.REJECTED) " +
      "AND NOT EXISTS (" +
      "    SELECT 1 FROM MemberBlock mb " +
      "    WHERE (mb.blockerMember = trh.giveItem.member AND mb.blockedMember = trh.takeItem.member) " +
      "       OR (mb.blockerMember = trh.takeItem.member AND mb.blockedMember = trh.giveItem.member)" +
      ")")
  Page<TradeRequestHistory> findByGiveItem(
      @Param("giveItem") Item giveItem, @Param("shouldIncludeRejected") boolean shouldIncludeRejected, Pageable pageable);

  // 요청한 내역 전체 조회 (AI 추천 정렬용 - 페이징/정렬 없이 전체 로드)
  @Query("SELECT trh FROM TradeRequestHistory trh " +
      "JOIN FETCH trh.takeItem ti " +
      "JOIN FETCH trh.giveItem gi " +
      "WHERE trh.giveItem = :giveItem " +
      "AND trh.giveItem.itemStatus = com.romrom.common.constant.ItemStatus.AVAILABLE " +
      "AND trh.tradeStatus <> com.romrom.common.constant.TradeStatus.CANCELED " +
      "AND (:shouldIncludeRejected = true OR trh.tradeStatus <> com.romrom.common.constant.TradeStatus.REJECTED) " +
      "AND NOT EXISTS (" +
      "    SELECT 1 FROM MemberBlock mb " +
      "    WHERE (mb.blockerMember = trh.giveItem.member AND mb.blockedMember = trh.takeItem.member) " +
      "       OR (mb.blockerMember = trh.takeItem.member AND mb.blockedMember = trh.giveItem.member)" +
      ")")
  List<TradeRequestHistory> findAllByGiveItem(
      @Param("giveItem") Item giveItem, @Param("shouldIncludeRejected") boolean shouldIncludeRejected);

  void deleteAllByTakeItemItemId(UUID itemId);

  void deleteAllByGiveItemItemId(UUID itemId);

  /**
   * 알림 발송 대상 회원 수집용: 특정 물품과 관련된 모든 거래 요청 조회 (giveItem/takeItem의 Member 페치 조인)
   * - 관리자 물품 삭제 시 영향받는 회원 ID 수집에 사용
   */
  @Query("SELECT t FROM TradeRequestHistory t " +
      "JOIN FETCH t.giveItem gi JOIN FETCH gi.member gm " +
      "JOIN FETCH t.takeItem ti JOIN FETCH ti.member tm " +
      "WHERE t.giveItem.itemId = :itemId OR t.takeItem.itemId = :itemId")
  List<TradeRequestHistory> findAllWithMembersByItemId(@Param("itemId") UUID itemId);

  /**
   * FK 위반 방지용: 특정 물품과 관련된 활성 거래 요청을 일괄 CANCELED 처리
   * - TRADED(거래 완료)·REJECTED(거절) 상태는 보존, 이미 CANCELED인 것도 제외
   * - 물품 삭제(사용자·관리자) 시 사용
   */
  @Modifying(flushAutomatically = true)
  @Query("UPDATE TradeRequestHistory t SET t.tradeStatus = com.romrom.common.constant.TradeStatus.CANCELED " +
      "WHERE (t.giveItem.itemId = :itemId OR t.takeItem.itemId = :itemId) " +
      "AND t.tradeStatus <> com.romrom.common.constant.TradeStatus.CANCELED " +
      "AND t.tradeStatus <> com.romrom.common.constant.TradeStatus.TRADED " +
      "AND t.tradeStatus <> com.romrom.common.constant.TradeStatus.REJECTED")
  void cancelAllActiveByItemId(@Param("itemId") UUID itemId);

  @Query("SELECT t FROM TradeRequestHistory t " +
      "JOIN FETCH t.takeItem ti " +
      "JOIN FETCH t.giveItem gi " +
      "WHERE t.tradeRequestHistoryId = :tradeRequestHistoryId")
  Optional<TradeRequestHistory> findByTradeRequestHistoryIdWithItems(UUID tradeRequestHistoryId);

  long countByTradeStatusIn(Collection<TradeStatus> statuses);

  /**
   * 교환 완료 물품의 남은 대기 요청 일괄 CANCELED (#859, 완료 건은 이미 TRADED라 제외됨)
   */
  @Modifying(flushAutomatically = true)
  @Query("UPDATE TradeRequestHistory t SET t.tradeStatus = com.romrom.common.constant.TradeStatus.CANCELED " +
      "WHERE (t.giveItem.itemId IN :itemIds OR t.takeItem.itemId IN :itemIds) " +
      "AND t.tradeStatus = com.romrom.common.constant.TradeStatus.PENDING")
  int cancelAllPendingByItemIds(@Param("itemIds") Collection<UUID> itemIds);

  /**
   * 관리자용 거래 이력 목록 조회 (상태 필터, 기간 필터, 검색어 지원)
   * - searchKeyword: takeItem/giveItem 물품명, 양쪽 회원 닉네임 대상 LIKE 검색
   */
  @Query(
      value = "SELECT t FROM TradeRequestHistory t " +
              "JOIN FETCH t.takeItem ti JOIN FETCH ti.member tm " +
              "JOIN FETCH t.giveItem gi JOIN FETCH gi.member gm " +
              "WHERE (:tradeStatus IS NULL OR t.tradeStatus = :tradeStatus) " +
              "AND (CAST(:startDate AS timestamp) IS NULL OR t.createdDate >= :startDate) " +
              "AND (CAST(:endDate AS timestamp) IS NULL OR t.createdDate <= :endDate) " +
              "AND (:searchKeyword IS NULL OR (" +
              "LOWER(ti.itemName) LIKE LOWER(CONCAT('%', CAST(:searchKeyword AS string), '%')) " +
              "OR LOWER(gi.itemName) LIKE LOWER(CONCAT('%', CAST(:searchKeyword AS string), '%')) " +
              "OR LOWER(tm.nickname) LIKE LOWER(CONCAT('%', CAST(:searchKeyword AS string), '%')) " +
              "OR LOWER(gm.nickname) LIKE LOWER(CONCAT('%', CAST(:searchKeyword AS string), '%'))))",
      countQuery = "SELECT COUNT(t) FROM TradeRequestHistory t " +
              "JOIN t.takeItem ti JOIN ti.member tm " +
              "JOIN t.giveItem gi JOIN gi.member gm " +
              "WHERE (:tradeStatus IS NULL OR t.tradeStatus = :tradeStatus) " +
              "AND (CAST(:startDate AS timestamp) IS NULL OR t.createdDate >= :startDate) " +
              "AND (CAST(:endDate AS timestamp) IS NULL OR t.createdDate <= :endDate) " +
              "AND (:searchKeyword IS NULL OR (" +
              "LOWER(ti.itemName) LIKE LOWER(CONCAT('%', CAST(:searchKeyword AS string), '%')) " +
              "OR LOWER(gi.itemName) LIKE LOWER(CONCAT('%', CAST(:searchKeyword AS string), '%')) " +
              "OR LOWER(tm.nickname) LIKE LOWER(CONCAT('%', CAST(:searchKeyword AS string), '%')) " +
              "OR LOWER(gm.nickname) LIKE LOWER(CONCAT('%', CAST(:searchKeyword AS string), '%'))))"
  )
  Page<TradeRequestHistory> findTradesForAdmin(
      @Param("tradeStatus") TradeStatus tradeStatus,
      @Param("startDate") LocalDateTime startDate,
      @Param("endDate") LocalDateTime endDate,
      @Param("searchKeyword") String searchKeyword,
      Pageable pageable
  );

  /**
   * 특정 물품이 포함된 활성 채팅 중인 거래 이력 조회 (교환완료 시스템 메시지 발송용)
   * - CHATTING / TRADE_COMPLETE_REQUESTED 상태만 조회 (이미 완료/취소된 건 제외)
   */
  @Query("SELECT t FROM TradeRequestHistory t " +
      "JOIN FETCH t.giveItem gi JOIN FETCH gi.member gm " +
      "JOIN FETCH t.takeItem ti JOIN FETCH ti.member tm " +
      "WHERE (t.giveItem.itemId = :itemId OR t.takeItem.itemId = :itemId) " +
      "AND t.tradeStatus IN (com.romrom.common.constant.TradeStatus.CHATTING, " +
      "                      com.romrom.common.constant.TradeStatus.TRADE_COMPLETE_REQUESTED)")
  List<TradeRequestHistory> findActiveChattingHistoriesByItemId(@Param("itemId") UUID itemId);

  /**
   * 관리자 대시보드용: 거래 상태별 건수를 단일 group by 집계로 반환 (기간 옵션)
   * - startDate/endDate 가 null 이면 전체 기간
   * - 상태마다 쿼리를 분기하지 않고 한 번에 집계 (데이터 주도 카드 렌더용)
   */
  // CAST(:param AS timestamp): 두 날짜가 모두 null일 때 PostgreSQL이 파라미터 타입을 추론 못해
  // "could not determine data type of parameter" 로 깨지는 문제 방지 (IS NULL 절에 명시 타입 부여)
  @Query("SELECT t.tradeStatus AS tradeStatus, COUNT(t) AS count FROM TradeRequestHistory t " +
      "WHERE (CAST(:startDate AS timestamp) IS NULL OR t.createdDate >= :startDate) " +
      "AND (CAST(:endDate AS timestamp) IS NULL OR t.createdDate <= :endDate) " +
      "GROUP BY t.tradeStatus")
  List<TradeStatusCountProjection> countGroupedByTradeStatus(
      @Param("startDate") LocalDateTime startDate,
      @Param("endDate") LocalDateTime endDate);

  /**
   * 관리자 대시보드용: 최근 교환완료(TRADED) 거래 N건 (양쪽 물품/회원 페치 조인)
   */
  @Query("SELECT t FROM TradeRequestHistory t " +
      "JOIN FETCH t.takeItem ti JOIN FETCH ti.member tm " +
      "JOIN FETCH t.giveItem gi JOIN FETCH gi.member gm " +
      "WHERE t.tradeStatus = com.romrom.common.constant.TradeStatus.TRADED " +
      "ORDER BY t.updatedDate DESC")
  List<TradeRequestHistory> findRecentTradedForAdmin(Pageable pageable);

  /**
   * 거래 상태별 집계 projection (status + count)
   */
  interface TradeStatusCountProjection {
    TradeStatus getTradeStatus();
    Long getCount();
  }

  // === Admin 360 View 전용: 회원 양쪽(give/take) 거래 메서드 ===

  // 회원이 giveItem 측인 거래(거래 요청자)
  @Query(value = "SELECT t FROM TradeRequestHistory t " +
      "JOIN FETCH t.giveItem gi JOIN FETCH gi.member " +
      "JOIN FETCH t.takeItem ti JOIN FETCH ti.member " +
      "WHERE t.giveItem.member.memberId = :memberId",
      countQuery = "SELECT count(t) FROM TradeRequestHistory t WHERE t.giveItem.member.memberId = :memberId")
  Page<TradeRequestHistory> findByGiveItemMemberId(@Param("memberId") UUID memberId, Pageable pageable);

  // 회원이 takeItem 측인 거래(거래 수신자)
  @Query(value = "SELECT t FROM TradeRequestHistory t " +
      "JOIN FETCH t.giveItem gi JOIN FETCH gi.member " +
      "JOIN FETCH t.takeItem ti JOIN FETCH ti.member " +
      "WHERE t.takeItem.member.memberId = :memberId",
      countQuery = "SELECT count(t) FROM TradeRequestHistory t WHERE t.takeItem.member.memberId = :memberId")
  Page<TradeRequestHistory> findByTakeItemMemberId(@Param("memberId") UUID memberId, Pageable pageable);

  // 회원 양쪽 합산 (BOTH)
  @Query(value = "SELECT t FROM TradeRequestHistory t " +
      "JOIN FETCH t.giveItem gi JOIN FETCH gi.member " +
      "JOIN FETCH t.takeItem ti JOIN FETCH ti.member " +
      "WHERE t.giveItem.member.memberId = :memberId OR t.takeItem.member.memberId = :memberId",
      countQuery = "SELECT count(t) FROM TradeRequestHistory t " +
          "WHERE t.giveItem.member.memberId = :memberId OR t.takeItem.member.memberId = :memberId")
  Page<TradeRequestHistory> findByMemberIdEitherSide(@Param("memberId") UUID memberId, Pageable pageable);

  long countByGiveItemMemberMemberId(UUID memberId);

  long countByTakeItemMemberMemberId(UUID memberId);

  @Query("SELECT count(t) FROM TradeRequestHistory t " +
      "WHERE (t.giveItem.member.memberId = :memberId OR t.takeItem.member.memberId = :memberId)")
  long countByMemberIdEitherSide(@Param("memberId") UUID memberId);

  @Query("SELECT count(t) FROM TradeRequestHistory t " +
      "WHERE (t.giveItem.member.memberId = :memberId OR t.takeItem.member.memberId = :memberId) " +
      "AND t.tradeStatus = :tradeStatus")
  long countByMemberIdEitherSideAndTradeStatus(@Param("memberId") UUID memberId, @Param("tradeStatus") TradeStatus tradeStatus);

  // 진행중 거래 일괄 CANCELED (FORCE_WITHDRAW용)
  @Modifying
  @Query("UPDATE TradeRequestHistory t SET t.tradeStatus = com.romrom.common.constant.TradeStatus.CANCELED " +
      "WHERE (t.giveItem.member.memberId = :memberId OR t.takeItem.member.memberId = :memberId) " +
      "AND t.tradeStatus IN (com.romrom.common.constant.TradeStatus.PENDING, " +
      "                       com.romrom.common.constant.TradeStatus.CHATTING, " +
      "                       com.romrom.common.constant.TradeStatus.TRADE_COMPLETE_REQUESTED)")
  int cancelAllOngoingByMemberId(@Param("memberId") UUID memberId);

  // 탈퇴 전 안내용 진행 중 거래 (대기·채팅 중·교환 완료 요청, 양쪽 물품·회원 페치, 최신순) (#862)
  // 대상 상태는 cancelAllOngoingByMemberId 와 같게 유지
  @Query("SELECT t FROM TradeRequestHistory t " +
      "JOIN FETCH t.giveItem gi JOIN FETCH gi.member gm " +
      "JOIN FETCH t.takeItem ti JOIN FETCH ti.member tm " +
      "WHERE (gm.memberId = :memberId OR tm.memberId = :memberId) " +
      "AND t.tradeStatus IN (com.romrom.common.constant.TradeStatus.PENDING, " +
      "                       com.romrom.common.constant.TradeStatus.CHATTING, " +
      "                       com.romrom.common.constant.TradeStatus.TRADE_COMPLETE_REQUESTED) " +
      "ORDER BY t.createdDate DESC")
  List<TradeRequestHistory> findAllOngoingByMemberIdWithItems(@Param("memberId") UUID memberId);

  // ===== 관리자 대시보드 분석 (#827) =====

  /**
   * 날짜별 거래 요청 (요청 생성 시점)
   */
  @Query(value = "SELECT TO_CHAR(created_date, 'YYYY-MM-DD') AS day, COUNT(*) AS count FROM trade_request_history "
      + "WHERE created_date BETWEEN :startDateTime AND :endDateTime GROUP BY TO_CHAR(created_date, 'YYYY-MM-DD')",
      nativeQuery = true)
  List<DailyCountProjection> countDailyTradeRequests(
      @Param("startDateTime") LocalDateTime startDateTime, @Param("endDateTime") LocalDateTime endDateTime);

  /**
   * 날짜별 거래 완료 (완료 시각 컬럼 없음 > 완료 상태의 마지막 수정 시각으로 근사)
   * tradeStatusOrdinal: TradeStatus는 ORDINAL(smallint) 저장
   */
  @Query(value = "SELECT TO_CHAR(updated_date, 'YYYY-MM-DD') AS day, COUNT(*) AS count FROM trade_request_history "
      + "WHERE trade_status = :tradeStatusOrdinal AND updated_date BETWEEN :startDateTime AND :endDateTime "
      + "GROUP BY TO_CHAR(updated_date, 'YYYY-MM-DD')", nativeQuery = true)
  List<DailyCountProjection> countDailyByTradeStatusUpdated(
      @Param("tradeStatusOrdinal") int tradeStatusOrdinal,
      @Param("startDateTime") LocalDateTime startDateTime, @Param("endDateTime") LocalDateTime endDateTime);

  // 내 보낸 요청 전체: 물품별 findByGiveItem 과 같은 조건 (#858)
  // 조건 4개: 내 물품 교환 가능·미삭제, 취소 제외, 거절은 shouldIncludeRejected=true 일 때만, 상호 차단 제외 (별칭 trh·ti·gi)
  String SENT_BY_MEMBER_CONDITION =
      "WHERE gi.member.memberId = :memberId " +
      "AND gi.isDeleted = false " +
      "AND gi.itemStatus = com.romrom.common.constant.ItemStatus.AVAILABLE " +
      "AND trh.tradeStatus <> com.romrom.common.constant.TradeStatus.CANCELED " +
      "AND (:shouldIncludeRejected = true OR trh.tradeStatus <> com.romrom.common.constant.TradeStatus.REJECTED) " +
      "AND NOT EXISTS (" +
      "    SELECT 1 FROM MemberBlock mb " +
      "    WHERE (mb.blockerMember = gi.member AND mb.blockedMember = ti.member) " +
      "       OR (mb.blockerMember = ti.member AND mb.blockedMember = gi.member)" +
      ")";

  @Query(value = "SELECT trh FROM TradeRequestHistory trh " +
      "JOIN FETCH trh.takeItem ti " +
      "JOIN FETCH trh.giveItem gi " +
      SENT_BY_MEMBER_CONDITION,
      countQuery = "SELECT COUNT(trh) FROM TradeRequestHistory trh " +
          "JOIN trh.takeItem ti " +
          "JOIN trh.giveItem gi " +
          SENT_BY_MEMBER_CONDITION)
  Page<TradeRequestHistory> findAllSentByGiveItemMemberId(
      @Param("memberId") UUID memberId, @Param("shouldIncludeRejected") boolean shouldIncludeRejected, Pageable pageable);

  // AI 추천 정렬용 (페이징·정렬 없이 전체 로드)
  @Query("SELECT trh FROM TradeRequestHistory trh " +
      "JOIN FETCH trh.takeItem ti " +
      "JOIN FETCH trh.giveItem gi " +
      SENT_BY_MEMBER_CONDITION)
  List<TradeRequestHistory> findAllSentListByGiveItemMemberId(
      @Param("memberId") UUID memberId, @Param("shouldIncludeRejected") boolean shouldIncludeRejected);

  // 탈퇴 회원이 보낸 요청의 한 줄 메시지 삭제 (#881)
  @Modifying
  @Query("UPDATE TradeRequestHistory t SET t.requestMessage = null WHERE t.giveItem IN "
      + "(SELECT i FROM Item i WHERE i.member.memberId = :memberId)")
  void eraseRequestMessagesBySenderId(@Param("memberId") UUID memberId);
}
