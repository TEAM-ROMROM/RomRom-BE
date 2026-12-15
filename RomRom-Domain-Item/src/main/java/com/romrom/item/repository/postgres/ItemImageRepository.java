package com.romrom.item.repository.postgres;

import org.springframework.data.jpa.repository.EntityGraph;
import com.romrom.item.entity.postgres.Item;
import com.romrom.item.entity.postgres.ItemImage;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ItemImageRepository extends JpaRepository<ItemImage, UUID> {

  List<ItemImage> findAllByItem(Item item);

  List<ItemImage> findAllByItem_ItemIdIn(List<UUID> itemIds);

  @Query("SELECT ii FROM ItemImage ii JOIN FETCH ii.item WHERE ii.item.itemId IN :itemIds ORDER BY ii.createdDate ASC")
  List<ItemImage> findAllByItemIdsWithItemOrderByCreatedDate(List<UUID> itemIds);

  List<ItemImage> findAllByItemIn(List<Item> items);

  void deleteByItemItemId(UUID itemId);

  void deleteAllByItem(Item item);

  List<ItemImage> findByItemAndFilePathIn(Item item, List<String> filePaths);

  @Query("SELECT ii.imageUrl FROM ItemImage ii WHERE ii.item.itemId IN :itemIds")
  List<String> findAllImageUrlsByItemIds(@Param("itemIds") List<UUID> itemIds);

  @Query("SELECT ii.imageUrl FROM ItemImage ii")
  List<String> findAllImageUrls();

  @Modifying
  void deleteAllByItem_ItemIdIn(List<UUID> itemIds);

  // 파일 삭제 권한 확인: 물품 소유자까지 함께 조회 (트랜잭션 밖 접근)
  @EntityGraph(attributePaths = {"item", "item.member"})
  List<ItemImage> findAllByImageUrlEndingWith(String urlSuffix);
}
