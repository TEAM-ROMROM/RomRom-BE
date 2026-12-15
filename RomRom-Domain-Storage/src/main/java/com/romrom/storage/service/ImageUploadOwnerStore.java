package com.romrom.storage.service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * 업로드한 회원 기록: 저장 전에 지우는 사진의 소유 확인용 (기록 만료 후에는 참조 기준)
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ImageUploadOwnerStore {

  private static final String UPLOADER_KEY_PREFIX = "image:uploader:";
  // 업로드 기록 보관 기간
  private static final Duration UPLOADER_RECORD_TTL = Duration.ofDays(30);

  private final StringRedisTemplate stringRedisTemplate;

  // 기록 실패 > 업로드는 성공 (해당 파일은 저장 전 삭제만 거부)
  public void record(String fileName, UUID uploaderMemberId) {
    try {
      stringRedisTemplate.opsForValue()
          .set(UPLOADER_KEY_PREFIX + fileName, uploaderMemberId.toString(), UPLOADER_RECORD_TTL);
    } catch (RuntimeException redisException) {
      log.warn("[image upload] uploader record failed : memberId={}, error={}", uploaderMemberId,
          redisException.getMessage());
    }
  }

  public Optional<UUID> findUploaderId(String fileName) {
    return Optional.ofNullable(stringRedisTemplate.opsForValue().get(UPLOADER_KEY_PREFIX + fileName))
        .map(UUID::fromString);
  }

  // 파일 삭제 후 기록 제거
  public void forget(String fileName) {
    stringRedisTemplate.delete(UPLOADER_KEY_PREFIX + fileName);
  }

  // 탈퇴: 해당 회원 기록 전체 제거 (SCAN, 기록은 30일 보관이라 범위가 작음)
  public void forgetRecordsOf(UUID memberId) {
    ScanOptions scanOptions = ScanOptions.scanOptions().match(UPLOADER_KEY_PREFIX + "*").count(500).build();
    List<String> keysToDelete = new ArrayList<>();
    try (Cursor<String> cursor = stringRedisTemplate.scan(scanOptions)) {
      while (cursor.hasNext()) {
        String key = cursor.next();
        if (memberId.toString().equals(stringRedisTemplate.opsForValue().get(key))) {
          keysToDelete.add(key);
        }
      }
    }
    keysToDelete.forEach(stringRedisTemplate::delete);
    log.info("[image upload] records removed : memberId={}, count={}", memberId, keysToDelete.size());
  }
}
