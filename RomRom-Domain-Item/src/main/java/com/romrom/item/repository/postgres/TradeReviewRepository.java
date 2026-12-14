package com.romrom.item.repository.postgres;

import com.romrom.common.constant.TradeReviewRating;
import com.romrom.common.constant.TradeReviewTag;
import com.romrom.common.dto.DailyCountProjection;
import com.romrom.common.dto.GroupCountProjection;
import com.romrom.item.entity.postgres.TradeRequestHistory;
import com.romrom.item.entity.postgres.TradeReview;
import com.romrom.member.entity.Member;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TradeReviewRepository extends JpaRepository<TradeReview, UUID> {

  // 동일 거래에 같은 작성자의 후기가 이미 존재하는지 확인
  boolean existsByTradeRequestHistoryAndReviewerMember(
      TradeRequestHistory tradeRequestHistory, Member reviewerMember);

  // reviewedMember의 memberId로 받은 후기 페이지 조회
  Page<TradeReview> findByReviewedMember_MemberId(UUID memberId, Pageable pageable);

  // 관리자 대시보드용: 기간 내 작성 후기 수 (startDate/endDate null이면 전체)
  // CAST(:param AS timestamp): 두 날짜가 모두 null일 때 PostgreSQL 타입 추론 실패 방지
  @Query(
      "SELECT COUNT(r) FROM TradeReview r " +
      "WHERE (CAST(:startDate AS timestamp) IS NULL OR r.createdDate >= :startDate) " +
      "AND (CAST(:endDate AS timestamp) IS NULL OR r.createdDate <= :endDate)")
  long countByCreatedDateBetweenNullable(
      @Param("startDate") LocalDateTime startDate,
      @Param("endDate") LocalDateTime endDate);

  /**
   * 관리자 후기 관리용 목록 조회 (평점/기간/블라인드여부 필터, 페이지네이션)
   * - tradeReviewRating / isBlindedFilter 가 null 이면 해당 필터 미적용
   * - 작성자/대상자는 항상 존재하므로 JOIN FETCH, 거래/거래물품(give·take)은 없을 수 있어 LEFT JOIN FETCH 로 deep-link 정보 노출
   * - 컬렉션(태그/이미지)은 MultipleBagFetchException 방지를 위해 페치 조인 제외
   */
  @Query(
      value = "SELECT r FROM TradeReview r " +
              "JOIN FETCH r.reviewerMember " +
              "JOIN FETCH r.reviewedMember " +
              "LEFT JOIN FETCH r.tradeRequestHistory trh " +
              "LEFT JOIN FETCH trh.giveItem " +
              "LEFT JOIN FETCH trh.takeItem " +
              "WHERE (:tradeReviewRating IS NULL OR r.tradeReviewRating = :tradeReviewRating) " +
              "AND (CAST(:startDate AS timestamp) IS NULL OR r.createdDate >= :startDate) " +
              "AND (CAST(:endDate AS timestamp) IS NULL OR r.createdDate <= :endDate) " +
              "AND (:isBlindedFilter IS NULL OR r.blindInfo.isBlinded = :isBlindedFilter)",
      countQuery = "SELECT COUNT(r) FROM TradeReview r " +
              "WHERE (:tradeReviewRating IS NULL OR r.tradeReviewRating = :tradeReviewRating) " +
              "AND (CAST(:startDate AS timestamp) IS NULL OR r.createdDate >= :startDate) " +
              "AND (CAST(:endDate AS timestamp) IS NULL OR r.createdDate <= :endDate) " +
              "AND (:isBlindedFilter IS NULL OR r.blindInfo.isBlinded = :isBlindedFilter)")
  Page<TradeReview> findReviewsForAdmin(
      @Param("tradeReviewRating") TradeReviewRating tradeReviewRating,
      @Param("startDate") LocalDateTime startDate,
      @Param("endDate") LocalDateTime endDate,
      @Param("isBlindedFilter") Boolean isBlindedFilter,
      Pageable pageable);

  // ===== 관리자 대시보드 분석 (#827) =====

  /**
   * 날짜별 신규 후기
   */
  @Query(value = "SELECT TO_CHAR(created_date, 'YYYY-MM-DD') AS day, COUNT(*) AS count FROM trade_review "
      + "WHERE created_date BETWEEN :startDateTime AND :endDateTime GROUP BY TO_CHAR(created_date, 'YYYY-MM-DD')",
      nativeQuery = true)
  List<DailyCountProjection> countDailyNewReviews(
      @Param("startDateTime") LocalDateTime startDateTime, @Param("endDateTime") LocalDateTime endDateTime);

  /**
   * 평점별 후기 수 (기간 내 작성)
   */
  @Query(value = "SELECT trade_review_rating AS group_key, COUNT(*) AS count FROM trade_review "
      + "WHERE created_date BETWEEN :startDateTime AND :endDateTime GROUP BY trade_review_rating", nativeQuery = true)
  List<GroupCountProjection> countGroupedByRating(
      @Param("startDateTime") LocalDateTime startDateTime, @Param("endDateTime") LocalDateTime endDateTime);

  // 거래 1건에 이 회원이 후기를 썼는지 (채팅방·거래 상세 후기 쓰기 버튼, #858)
  boolean existsByTradeRequestHistory_TradeRequestHistoryIdAndReviewerMember_MemberId(
      UUID tradeRequestHistoryId, UUID reviewerMemberId);

  /**
   * 받은 후기 평점별 수 (블라인드 제외)
   */
  @Query("SELECT r.tradeReviewRating AS tradeReviewRating, COUNT(r) AS count FROM TradeReview r " +
      "WHERE r.reviewedMember.memberId = :memberId " +
      "AND (r.blindInfo.isBlinded IS NULL OR r.blindInfo.isBlinded = false) " +
      "GROUP BY r.tradeReviewRating")
  List<RatingCountProjection> countReceivedRatingsByMemberId(@Param("memberId") UUID memberId);

  /**
   * 받은 후기 세부 태그별 선택 수 (블라인드 제외)
   */
  @Query("SELECT tag AS tradeReviewTag, COUNT(r) AS count FROM TradeReview r JOIN r.tradeReviewTags tag " +
      "WHERE r.reviewedMember.memberId = :memberId " +
      "AND (r.blindInfo.isBlinded IS NULL OR r.blindInfo.isBlinded = false) " +
      "GROUP BY tag")
  List<TagCountProjection> countReceivedTagsByMemberId(@Param("memberId") UUID memberId);

  interface RatingCountProjection {
    TradeReviewRating getTradeReviewRating();

    Long getCount();
  }

  interface TagCountProjection {
    TradeReviewTag getTradeReviewTag();

    Long getCount();
  }

  // 탈퇴 회원이 쓴 후기 한마디 삭제, 평점·태그 유지 (#881)
  @Modifying
  @Query("UPDATE TradeReview r SET r.reviewComment = null WHERE r.reviewerMember.memberId = :memberId")
  void eraseReviewCommentsByReviewerId(@Param("memberId") UUID memberId);
}
