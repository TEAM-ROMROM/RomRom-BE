package com.romrom.item.service;

import static org.mockito.Mockito.verifyNoInteractions;

import com.romrom.common.repository.EmbeddingRepository;
import com.romrom.item.repository.mongo.LikeHistoryRepository;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * 탈퇴 물품 정리는 PostgreSQL만 (MongoDB 좋아요 이력은 커밋 후 작업, #881)
 */
class ItemWithdrawalCleanupTest {

  @Test
  @DisplayName("탈퇴 트랜잭션의 물품 정리 > 좋아요 이력(MongoDB) 호출 없음")
  void doesNotTouchLikeHistory() {
    LikeHistoryRepository likeHistoryRepository = Mockito.mock(LikeHistoryRepository.class);
    ItemService itemService = Mockito.mock(ItemService.class, Mockito.withSettings().defaultAnswer(Mockito.RETURNS_DEFAULTS));
    for (java.lang.reflect.Field field : ItemService.class.getDeclaredFields()) {
      if (java.lang.reflect.Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()
          || field.getType() == String.class) {
        continue;
      }
      org.springframework.test.util.ReflectionTestUtils.setField(itemService, field.getName(),
          field.getType() == LikeHistoryRepository.class ? likeHistoryRepository : Mockito.mock(field.getType()));
    }
    UUID memberId = UUID.randomUUID();
    com.romrom.item.repository.postgres.ItemRepository itemRepository =
        (com.romrom.item.repository.postgres.ItemRepository) org.springframework.test.util.ReflectionTestUtils
            .getField(itemService, "itemRepository");
    Mockito.when(itemRepository.findAllIdsByMemberId(memberId)).thenReturn(List.of(UUID.randomUUID()));
    Mockito.doCallRealMethod().when(itemService).deleteAllRelatedItemInfoByMemberId(memberId);

    itemService.deleteAllRelatedItemInfoByMemberId(memberId);

    verifyNoInteractions(likeHistoryRepository);
  }
}
