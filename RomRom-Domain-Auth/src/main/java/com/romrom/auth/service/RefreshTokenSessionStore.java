package com.romrom.auth.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Component;

/**
 * 로그인 세션별 갱신 토큰: 기준 토큰 1개 + 그 토큰으로 발급한 토큰들
 * 기준 재사용 > 발급 목록 추가 (재시도·동시 요청), 발급분 사용 > 그 토큰이 새 기준
 */
@Component
@RequiredArgsConstructor
public class RefreshTokenSessionStore {

  // Redis 키: RTS:{sessionId}, 값: "기준,발급1,발급2" (토큰 SHA-256)
  private static final String SESSION_KEY_PREFIX = "RTS:";
  private static final String FINGERPRINT_DELIMITER = ",";
  // 기준 토큰 하나로 동시에 인정하는 발급분 상한
  private static final int MAX_ISSUED_TOKENS = 5;

  private final RedisTemplate<String, Object> redisTemplate;

  /**
   * 재발급 반영: 쓸 수 있는 토큰 확인 > 새 토큰 기록. 지난 토큰이면 false (저장값 없으면 인정: 기존 로그인 유지)
   * synchronized: 동시 요청의 읽기·쓰기 겹침 방지 (운영 인스턴스 1개)
   */
  public synchronized boolean rotate(String sessionId, String presentedToken, String issuedToken, long ttlMilliseconds) {
    String sessionKey = SESSION_KEY_PREFIX + sessionId;
    String presented = fingerprint(presentedToken);
    Object storedValue = redisTemplate.opsForValue().get(sessionKey);

    List<String> fingerprints = new ArrayList<>();
    if (storedValue == null) {
      fingerprints.add(presented);
    } else {
      fingerprints.addAll(Arrays.asList(storedValue.toString().split(FINGERPRINT_DELIMITER)));
      int presentedIndex = fingerprints.indexOf(presented);
      if (presentedIndex < 0) {
        return false;
      }
      // 발급분 사용 > 기준 교체 (이전 기준·형제 토큰 폐기)
      if (presentedIndex > 0) {
        fingerprints = new ArrayList<>(List.of(presented));
      }
    }

    fingerprints.add(fingerprint(issuedToken));
    if (fingerprints.size() > MAX_ISSUED_TOKENS + 1) {
      fingerprints.remove(1);
    }
    redisTemplate.opsForValue().set(sessionKey, String.join(FINGERPRINT_DELIMITER, fingerprints),
        ttlMilliseconds, TimeUnit.MILLISECONDS);
    return true;
  }

  private String fingerprint(String token) {
    try {
      byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest);
    } catch (NoSuchAlgorithmException unavailable) {
      throw new IllegalStateException(unavailable);
    }
  }
}
