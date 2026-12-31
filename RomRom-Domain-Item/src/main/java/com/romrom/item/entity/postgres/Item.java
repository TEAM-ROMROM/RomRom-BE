package com.romrom.item.entity.postgres;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.romrom.common.constant.ItemAdminDeleteReason;
import com.romrom.common.constant.ItemCategory;
import com.romrom.common.constant.ItemCondition;
import com.romrom.common.constant.ItemStatus;
import com.romrom.common.constant.ItemTradeOption;
import com.romrom.common.converter.ProductCategoryConverter;
import com.romrom.common.entity.postgres.BasePostgresEntity;
import com.romrom.member.entity.Member;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.SuperBuilder;
import lombok.extern.slf4j.Slf4j;
import org.locationtech.jts.geom.Point;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Slf4j
@Entity
@Getter
@Setter
@SuperBuilder
@AllArgsConstructor
@NoArgsConstructor
@ToString(callSuper = true, exclude = {"itemImages", "member"})
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
public class Item extends BasePostgresEntity {

  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  @Column(nullable = false, updatable = false)
  private UUID itemId; // PK

  @ManyToOne(fetch = FetchType.LAZY)
  private Member member;

  @Builder.Default
  @OneToMany(mappedBy = "item", cascade = CascadeType.ALL, orphanRemoval = true)
  private List<ItemImage> itemImages = new ArrayList<>();

  @Column(nullable = false)
  private String itemName; // 물품명

  @Column(length = 2048)
  private String itemDescription; // 물품 상세설명

  // Integer -> ItemCategory 로 매핑 ( 실제 DB 저장은 Integer )
  @Convert(converter = ProductCategoryConverter.class)
  private ItemCategory itemCategory; // 물품 카테고리

  @Enumerated(EnumType.STRING)
  private ItemCondition itemCondition; // 물품 외관 상태

  @Enumerated(EnumType.STRING)
  private ItemStatus itemStatus; // 물품 거래 상태

  @ElementCollection
  private List<ItemTradeOption> itemTradeOptions = new ArrayList<>(); // 옵션 (추가금, 직거래만, 택배거래만)

  // 희망 교환 카테고리 (0~3개, 비어 있으면 상관없음) (#862)
  @Builder.Default
  @ElementCollection
  @CollectionTable(name = "item_wanted_item_category", joinColumns = @JoinColumn(name = "item_item_id"))
  @Enumerated(EnumType.STRING)
  @Column(name = "wanted_item_category", length = 50)
  private List<ItemCategory> wantedItemCategories = new ArrayList<>();

  @Column(columnDefinition = "geometry(Point, 4326)")
  @JsonIgnore
  private Point location; // 거래 희망 위치

  @Builder.Default
  private Integer likeCount = 0; // 좋아요 수

  @Builder.Default
  private Integer price = 0; // 가격

  @Builder.Default
  @Column(nullable = false)
  private Boolean isAiPredictedPrice = false; // AI 가격측정 여부

  public void addItemImage(ItemImage itemImage) {
    this.getItemImages().add(itemImage);
    itemImage.setItem(this);
  }

  public void removeItemImage(ItemImage itemImage) {
    this.getItemImages().remove(itemImage);
    itemImage.setItem(null);
  }

  public void increaseLikeCount() {
    likeCount++;
  }
  public void decreaseLikeCount() {
    likeCount--;
    if(likeCount < 0) likeCount = 0;
    log.warn("좋아요 개수 0개 처리 : 좋아요 개수는 음수가 될 수 없습니다.");
  }

  // 아이템 삭제 여부
  @Column(nullable = false)
  @Builder.Default
  @JsonIgnore
  private Boolean isDeleted = false;

  // 삭제 시각: 삭제 후 30일 뒤 거래 희망 장소를 비우는 기준 (#924)
  @JsonIgnore
  private LocalDateTime deletedDate;

  // 삭제 표시와 삭제 시각을 함께 기록 (처음 시각 유지, 되살리면 비움)
  public void setIsDeleted(Boolean isDeleted) {
    this.isDeleted = isDeleted;
    if (!Boolean.TRUE.equals(isDeleted)) {
      deletedDate = null;
    } else if (deletedDate == null) {
      deletedDate = LocalDateTime.now();
    }
  }

  @Enumerated(EnumType.STRING)
  private ItemAdminDeleteReason adminDeleteReason; // 관리자 삭제 사유 카테고리

  @Column(length = 500)
  private String adminDeleteDetail; // 관리자 삭제 상세 사유 (내부용, 사용자 비공개)

  @Builder.Default
  @Column(nullable = false)
  private Boolean isAdminHidden = false; // 관리자 노출 차단 여부 (단순 플래그라 응답 노출 무해, 관리자 화면 표시용)

  @Column(length = 500)
  @JsonIgnore
  private String adminHideReason; // 관리자 노출 차단 사유 (내부용, 일반 응답 노출 금지)

  private LocalDateTime promotionExpiresAt; // 롬업 우선 노출 만료 일시 (#819, null 또는 과거면 미노출)

  private LocalDateTime reservedAt; // 예약중 시작 일시 (채팅 시작 시 설정, 진행 중 거래가 없으면 해제, #859)

  @Transient
  private Boolean isBlocked; // 현재 사용자와 물품 등록자 간 차단 여부

  @Transient
  private Boolean isReported; // 현재 사용자가 이 물품을 신고했는지 여부

  @Transient
  private Boolean isRecommended;

  // 거래 희망 위치 행정구역 (등록·수정 시 앱이 보낸 값, 값 없는 물품 null > 앱이 좌표로 변환, #858)
  @JsonIgnore
  private String tradeSiDo;

  @JsonIgnore
  private String tradeSiGunGu;

  @JsonIgnore
  private String tradeEupMyoenDong;

  @JsonIgnore
  private String tradeRi;

  @Transient
  private Boolean isLiked; // 현재 사용자 좋아요 여부 (피드 목록 일괄 조회, 미조회 > null)

  // 거래 희망 위치 표시 주소 "시도 시군구 읍면동" (리 제외, 행정구역 없음 > null)
  @JsonProperty(value = "address", access = JsonProperty.Access.READ_ONLY)
  public String getAddress() {
    if (isBlank(tradeSiDo) || isBlank(tradeSiGunGu) || isBlank(tradeEupMyoenDong)) {
      return null;
    }
    return tradeSiDo.trim() + " " + tradeSiGunGu.trim() + " " + tradeEupMyoenDong.trim();
  }

  /**
   * 거래 희망 위치 행정구역 교체 (시도·시군구·읍면동 중 하나라도 없음 > 전체 비움)
   */
  public void replaceTradeLocationArea(String siDo, String siGunGu, String eupMyoenDong, String ri) {
    boolean hasTradeLocationArea = !isBlank(siDo) && !isBlank(siGunGu) && !isBlank(eupMyoenDong);
    this.tradeSiDo = hasTradeLocationArea ? siDo.trim() : null;
    this.tradeSiGunGu = hasTradeLocationArea ? siGunGu.trim() : null;
    this.tradeEupMyoenDong = hasTradeLocationArea ? eupMyoenDong.trim() : null;
    this.tradeRi = hasTradeLocationArea && !isBlank(ri) ? ri.trim() : null;
  }

  private static boolean isBlank(String text) {
    return text == null || text.isBlank();
  }

  // JSON 직렬화를 위한 위도/경도 getter 메서드
  @JsonProperty("longitude")
  public Double getLongitude() {
    return location != null ? location.getX() : null;
  }

  @JsonProperty("latitude")
  public Double getLatitude() {
    return location != null ? location.getY() : null;
  }

  // 롬업 우선 노출 중 여부 (앱 "노출 중" 표시용, 만료 일시 기준 계산)
  @JsonProperty(value = "isPromoted", access = JsonProperty.Access.READ_ONLY)
  public Boolean getIsPromoted() {
    return promotionExpiresAt != null && promotionExpiresAt.isAfter(LocalDateTime.now());
  }

  // 예약중 여부 (교환 가능 물품만, 구버전 앱 호환 위해 ItemStatus 대신 별도 필드)
  @JsonProperty(value = "isReserved", access = JsonProperty.Access.READ_ONLY)
  public Boolean getIsReserved() {
    return reservedAt != null && itemStatus == ItemStatus.AVAILABLE;
  }

  // 이미 예약중이면 최초 시각 유지
  public void reserve() {
    if (this.reservedAt == null) {
      this.reservedAt = LocalDateTime.now();
    }
  }

  // 거래 진행 불가: 삭제 또는 교환 완료 (#927)
  public boolean isUnavailableForTrade() {
    return Boolean.TRUE.equals(isDeleted) || itemStatus == ItemStatus.EXCHANGED;
  }

  public void releaseReservation() {
    this.reservedAt = null;
  }

  /**
   * 임베딩 입력 텍스트: "물품명, 설명" (등록·수정·관리자 수정 공통, 바꾸면 기존 벡터와 검색 기준이 어긋남)
   */
  public String toEmbeddingText() {
    return itemName + ", " + itemDescription;
  }
}
