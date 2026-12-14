package com.romrom.item.repository.postgres;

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

  boolean existsByImageUrlEndingWith(String imageUrlSuffix);
}
