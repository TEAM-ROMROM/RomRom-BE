package com.romrom.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.romrom.auth.dto.LoginIdentity;
import com.romrom.common.constant.SocialPlatform;
import com.romrom.member.entity.Member;
import com.romrom.member.service.ForceWithdrawLoginBlockStore;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class ForceWithdrawLoginBlockServiceTest {

  private static final String TEST_KEY = "unit-test-hmac-key-0123456789-abcdefghij";
  private static final String OTHER_KEY = "another-unit-test-key-0123456789-abcdefgh";

  // 저장소 대역: 저장된 해시를 메모리에 두고 유효 여부는 만료 시각 기준으로 판단
  static class InMemoryStore extends ForceWithdrawLoginBlockStore {
    final Set<String> savedHashes = new HashSet<>();
    LocalDateTime lastBlockedAt;

    InMemoryStore() {
      super(null);
    }

    @Override
    public void saveAll(Collection<String> identifierHashes, LocalDateTime blockedAt) {
      savedHashes.addAll(identifierHashes);
      lastBlockedAt = blockedAt;
    }

    @Override
    public boolean hasActiveBlock(String identifierHash, LocalDateTime now) {
      return savedHashes.contains(identifierHash) && lastBlockedAt.plusYears(1).isAfter(now);
    }
  }

  private final InMemoryStore store = new InMemoryStore();

  private ForceWithdrawLoginBlockService service(String key) {
    return new ForceWithdrawLoginBlockService(store, new MockEnvironment(), key);
  }

  private static Member member(String email, String firebaseUid) {
    Member member = new Member();
    member.setEmail(email);
    member.setFirebaseUid(firebaseUid);
    return member;
  }

  private static LoginIdentity googleIdentity(String email) {
    return new LoginIdentity(SocialPlatform.GOOGLE, email, true, null, null, List.of());
  }

  private static LoginIdentity kakaoIdentity(String kakaoNumber, String email) {
    return new LoginIdentity(SocialPlatform.KAKAO, email, true, null, "kakao:" + kakaoNumber,
        List.of("kakao:" + kakaoNumber));
  }

  @Test
  void savesOnlyHashesAndNeverTheOriginalIdentifier() {
    service(TEST_KEY).registerAfterCommit(member("Bad.User@Example.com", "kakao:12345"));

    assertThat(store.savedHashes).hasSize(2);
    assertThat(store.savedHashes).allSatisfy(identifierHash -> {
      assertThat(identifierHash).matches("[0-9a-f]{64}");
      assertThat(identifierHash).doesNotContain("12345").doesNotContain("example");
    });
  }

  @Test
  void sameIdentifierWithDifferentKeyProducesDifferentHash() {
    service(TEST_KEY).registerAfterCommit(member("a@example.com", null));
    Set<String> withFirstKey = new HashSet<>(store.savedHashes);
    store.savedHashes.clear();
    service(OTHER_KEY).registerAfterCommit(member("a@example.com", null));

    assertThat(store.savedHashes).isNotEmpty().doesNotContainAnyElementsOf(withFirstKey);
  }

  @Test
  void googleEmailMatchIgnoresCaseAndWhitespace() {
    var service = service(TEST_KEY);
    service.registerAfterCommit(member("  Bad.User@Example.com ", null));

    assertThat(service.isBlocked(googleIdentity("bad.user@example.COM"))).isTrue();
    assertThat(service.isBlocked(googleIdentity("someone.else@example.com"))).isFalse();
  }

  @Test
  void kakaoNumberMatchBlocksEvenWithoutEmail() {
    var service = service(TEST_KEY);
    service.registerAfterCommit(member(null, "kakao:777"));

    assertThat(service.isBlocked(kakaoIdentity("777", null))).isTrue();
    assertThat(service.isBlocked(kakaoIdentity("778", null))).isFalse();
  }

  @Test
  void blockExpiresAfterOneYear() {
    var service = service(TEST_KEY);
    service.registerAfterCommit(member("a@example.com", null));
    store.lastBlockedAt = LocalDateTime.now().minusYears(1).minusDays(1);

    assertThat(service.isBlocked(googleIdentity("a@example.com"))).isFalse();
  }

  @Test
  void prodStartupFailsWhenKeyIsMissingOrTooShort() {
    MockEnvironment prodEnvironment = new MockEnvironment();
    prodEnvironment.setActiveProfiles("prod");

    assertThatThrownBy(() -> new ForceWithdrawLoginBlockService(store, prodEnvironment, ""))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> new ForceWithdrawLoginBlockService(store, prodEnvironment, "short-key"))
        .isInstanceOf(IllegalStateException.class);
    assertThat(new ForceWithdrawLoginBlockService(store, prodEnvironment, TEST_KEY).isEnabled()).isTrue();
  }

  @Test
  void nonProdWithoutKeyIsDisabledAndNeverTouchesStorage() {
    ForceWithdrawLoginBlockStore mockStore = mock(ForceWithdrawLoginBlockStore.class);
    var service = new ForceWithdrawLoginBlockService(mockStore, new MockEnvironment(), "");

    service.registerAfterCommit(member("a@example.com", null));

    assertThat(service.isEnabled()).isFalse();
    assertThat(service.isBlocked(googleIdentity("a@example.com"))).isFalse();
    verify(mockStore, never()).saveAll(anyCollection(), any());
    verify(mockStore, never()).hasActiveBlock(any(), any());
  }
}
