package com.romrom.storage.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

// 업로더 기록: 탈퇴 회원 것만 SCAN으로 찾아 삭제 (다른 회원 기록은 유지)
class ImageUploadOwnerStoreTest {

  private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
  @SuppressWarnings("unchecked")
  private final ValueOperations<String, String> values = mock(ValueOperations.class);
  private final ImageUploadOwnerStore store = new ImageUploadOwnerStore(redis);
  private final UUID withdrawn = UUID.randomUUID();
  private final UUID other = UUID.randomUUID();

  @SuppressWarnings("unchecked")
  private Cursor<String> cursorOf(List<String> keys) {
    Cursor<String> cursor = mock(Cursor.class);
    Iterator<String> iterator = keys.iterator();
    when(cursor.hasNext()).thenAnswer(call -> iterator.hasNext());
    when(cursor.next()).thenAnswer(call -> iterator.next());
    return cursor;
  }

  @Test
  void forgetRecordsOfRemovesOnlyThatMembersRecords() {
    when(redis.opsForValue()).thenReturn(values);
    Cursor<String> cursor = cursorOf(List.of("image:uploader:a.webp", "image:uploader:b.webp"));
    when(redis.scan(any(ScanOptions.class))).thenReturn(cursor);
    when(values.get("image:uploader:a.webp")).thenReturn(withdrawn.toString());
    when(values.get("image:uploader:b.webp")).thenReturn(other.toString());

    store.forgetRecordsOf(withdrawn);

    verify(redis).delete("image:uploader:a.webp");
    verify(redis, never()).delete("image:uploader:b.webp");
  }

  @Test
  void forgetRemovesOneFileRecord() {
    store.forget("a.webp");

    verify(redis).delete("image:uploader:a.webp");
    assertThat(true).isTrue();
  }
}
