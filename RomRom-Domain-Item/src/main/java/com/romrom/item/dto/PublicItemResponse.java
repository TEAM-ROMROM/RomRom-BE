package com.romrom.item.dto;

import com.romrom.item.entity.postgres.Item;
import com.romrom.item.entity.postgres.ItemImage;
import java.util.List;
import java.util.UUID;
import lombok.Builder;
import lombok.Getter;

/**
 * 공개 물품 조회 응답 (로그인 없음): 공유 미리보기가 쓰는 값만, 모양은 ItemResponse 의 item 그대로
 * 회원·위치·관리 정보는 담지 않음
 */
@Getter
@Builder
public class PublicItemResponse {

  private final PublicItem item;

  @Getter
  @Builder
  public static class PublicItem {

    private final UUID itemId;
    private final String itemName;
    private final String itemDescription;
    private final Integer price;
    private final List<PublicItemImage> itemImages;
  }

  @Getter
  @Builder
  public static class PublicItemImage {

    private final String imageUrl;
  }

  public static PublicItemResponse from(Item item) {
    List<ItemImage> itemImages = item.getItemImages() == null ? List.of() : item.getItemImages();
    return PublicItemResponse.builder()
        .item(PublicItem.builder()
            .itemId(item.getItemId())
            .itemName(item.getItemName())
            .itemDescription(item.getItemDescription())
            .price(item.getPrice())
            // 지연 로딩 목록을 트랜잭션 안에서 복사
            .itemImages(itemImages.stream()
                .map(itemImage -> PublicItemImage.builder().imageUrl(itemImage.getImageUrl()).build())
                .toList())
            .build())
        .build();
  }
}
