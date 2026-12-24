package com.romrom.auth.service;

import com.romrom.auth.dto.LoginIdentity;
import com.romrom.member.entity.Member;
import com.romrom.member.service.ForceWithdrawLoginBlockStore;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 강제 탈퇴 회원 재가입 차단: 식별값 HMAC 해시 보관(1년) > 로그인 때 대조
 * 식별값 2종: 카카오 회원번호(kakao:{번호}), 인증된 이메일(소문자) > 원문은 저장·로그하지 않음
 * 운영(prod)은 키가 없으면 시작 실패, 그 외 환경은 경고 후 차단 기능 비활성
 */
@Service
@Slf4j
public class ForceWithdrawLoginBlockService {

  private static final String PRODUCTION_PROFILE = "prod";
  private static final String HMAC_ALGORITHM = "HmacSHA256";
  private static final int MINIMUM_KEY_LENGTH = 32;
  // 차단 목록 해시 입력 접두사: uid 접두사가 바뀌어도 유지 (저장된 해시와 연결)
  private static final String KAKAO_IDENTIFIER_PREFIX = "kakao:";
  private static final String EMAIL_IDENTIFIER_PREFIX = "email:";

  private final ForceWithdrawLoginBlockStore blockStore;
  private final SecretKeySpec hmacKey;

  public ForceWithdrawLoginBlockService(
      ForceWithdrawLoginBlockStore blockStore,
      Environment environment,
      @Value("${withdrawal-block.hmac-key:}") String hmacKeyText) {
    this.blockStore = blockStore;
    boolean isKeyUsable = hmacKeyText != null && hmacKeyText.length() >= MINIMUM_KEY_LENGTH;
    if (!isKeyUsable && environment.acceptsProfiles(Profiles.of(PRODUCTION_PROFILE))) {
      throw new IllegalStateException(
          "withdrawal-block.hmac-key must be at least " + MINIMUM_KEY_LENGTH + " chars in prod (env WITHDRAWAL_BLOCK_HMAC_KEY)");
    }
    if (isKeyUsable) {
      this.hmacKey = new SecretKeySpec(hmacKeyText.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM);
    } else {
      this.hmacKey = null;
      log.warn("[force withdraw block] disabled : withdrawal-block.hmac-key not set (non-prod only)");
    }
  }

  public boolean isEnabled() {
    return hmacKey != null;
  }

  /**
   * 강제 탈퇴 시 호출(식별자 삭제 전): 해시를 지금 계산 > 트랜잭션 커밋 후 저장 (롤백되면 저장 안 함)
   */
  public void registerAfterCommit(Member member) {
    if (!isEnabled()) {
      return;
    }
    List<String> identifierHashes = toIdentifierHashes(member);
    if (identifierHashes.isEmpty()) {
      log.warn("[force withdraw block] no identifier to block : memberId={}", member.getMemberId());
      return;
    }
    if (!TransactionSynchronizationManager.isSynchronizationActive()) {
      saveHashes(identifierHashes);
      return;
    }
    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
      @Override
      public void afterCommit() {
        saveHashes(identifierHashes);
      }
    });
  }

  /**
   * 로그인 신원이 강제 탈퇴 회원의 식별값과 같은지 (만료된 기록은 TTL 삭제 전이라도 무시)
   */
  public boolean isBlocked(LoginIdentity identity) {
    if (!isEnabled()) {
      return false;
    }
    LocalDateTime now = LocalDateTime.now();
    return toIdentifierHashes(identity).stream()
        .anyMatch(identifierHash -> blockStore.hasActiveBlock(identifierHash, now));
  }

  private void saveHashes(List<String> identifierHashes) {
    blockStore.saveAll(identifierHashes, LocalDateTime.now());
    log.info("[force withdraw block] registered : hashCount={}", identifierHashes.size());
  }

  private List<String> toIdentifierHashes(Member member) {
    List<String> identifiers = new ArrayList<>();
    if (member.getFirebaseUid() != null && member.getFirebaseUid().startsWith(LoginIdentityResolver.KAKAO_UID_PREFIX)) {
      identifiers.add(KAKAO_IDENTIFIER_PREFIX + member.getFirebaseUid().substring(LoginIdentityResolver.KAKAO_UID_PREFIX.length()));
    }
    addEmailIdentifier(identifiers, member.getEmail());
    return identifiers.stream().map(this::hash).toList();
  }

  private List<String> toIdentifierHashes(LoginIdentity identity) {
    List<String> identifiers = new ArrayList<>();
    if (identity.kakaoFirebaseUid() != null) {
      identifiers.add(KAKAO_IDENTIFIER_PREFIX + identity.kakaoFirebaseUid().substring(LoginIdentityResolver.KAKAO_UID_PREFIX.length()));
    }
    addEmailIdentifier(identifiers, identity.verifiedEmail());
    return identifiers.stream().map(this::hash).toList();
  }

  private void addEmailIdentifier(List<String> identifiers, String email) {
    if (email != null && !email.isBlank()) {
      identifiers.add(EMAIL_IDENTIFIER_PREFIX + email.trim().toLowerCase());
    }
  }

  private String hash(String identifier) {
    try {
      Mac mac = Mac.getInstance(HMAC_ALGORITHM);
      mac.init(hmacKey);
      return HexFormat.of().formatHex(mac.doFinal(identifier.getBytes(StandardCharsets.UTF_8)));
    } catch (java.security.GeneralSecurityException hashFailure) {
      throw new IllegalStateException("HMAC hashing failed", hashFailure);
    }
  }
}
