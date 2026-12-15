package com.romrom.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.firebase.auth.FirebaseToken;
import com.romrom.auth.dto.LoginProfile;
import com.romrom.auth.dto.LoginRequest;
import com.romrom.auth.jwt.JwtUtil;
import com.romrom.common.constant.AccountStatus;
import com.romrom.common.constant.Role;
import com.romrom.common.constant.SocialPlatform;
import com.romrom.common.exception.CustomException;
import com.romrom.common.exception.EmailAlreadyRegisteredException;
import com.romrom.member.entity.Member;
import com.romrom.member.repository.MemberRepository;
import com.romrom.member.repository.mongo.SanctionHistoryRepository;
import com.romrom.member.service.LoginHistoryService;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

// 로그인 신원: 검증된 토큰 값만 사용
@ExtendWith(MockitoExtension.class)
class AuthServiceLoginIdentityTest {

  private static final String VICTIM_EMAIL = "victim@example.com";

  @Mock MemberRepository memberRepository;
  @Mock SanctionHistoryRepository sanctionHistoryRepository;
  @Mock JwtUtil jwtUtil;
  @Mock RedisTemplate<String, Object> redisTemplate;
  @Mock ValueOperations<String, Object> valueOperations;
  @Mock FirebaseTokenVerifier firebaseTokenVerifier;
  @Mock LoginHistoryService loginHistoryService;
  @Mock ForceWithdrawLoginBlockService forceWithdrawLoginBlockService;
  @InjectMocks AuthService authService;

  @BeforeEach
  void setUp() {
    lenient().when(redisTemplate.opsForValue()).thenReturn(valueOperations);
    lenient().when(memberRepository.save(any(Member.class))).thenAnswer(invocation -> {
      Member savedMember = invocation.getArgument(0);
      if (savedMember.getMemberId() == null) {
        savedMember.setMemberId(UUID.randomUUID());
      }
      return savedMember;
    });
  }

  // ===== 강제 탈퇴 재가입 차단 =====

  @Test
  void blockedIdentityGetsSuspendedStyleResponseWithoutAnyMemberLookup() {
    givenToken("google.com", "google-uid", "blocked@example.com", true, Map.of());
    when(forceWithdrawLoginBlockService.isBlocked(any())).thenReturn(true);

    var response = authService.login(request("google.com", null, null));

    assertThat(response.getAccessToken()).isNull();
    assertThat(response.getRefreshToken()).isNull();
    assertThat(response.getAccountStatus()).isEqualTo(AccountStatus.SUSPENDED_ACCOUNT);
    verify(memberRepository, never()).save(any(Member.class));
    verify(memberRepository, never()).findByEmail(any());
  }

  @Test
  void blockedKakaoIdentityIsRejectedBeforeAccountCreation() {
    givenToken("custom", "kakao:999", null, false, Map.of());
    when(forceWithdrawLoginBlockService.isBlocked(any())).thenReturn(true);

    var response = authService.login(request("kakao", null, null));

    assertThat(response.getAccessToken()).isNull();
    verify(memberRepository, never()).save(any(Member.class));
  }

  // ===== 공격 =====

  @Test
  void kakaoRequestEmailNeverSelectsAMember() {
    Member victim = member(SocialPlatform.KAKAO, VICTIM_EMAIL, null);
    lenient().when(memberRepository.findByEmail(VICTIM_EMAIL)).thenReturn(Optional.of(victim));
    givenToken("custom", "kakao:999", null, false, Map.of());

    authService.login(request("kakao", VICTIM_EMAIL, null));

    assertThat(savedMember()).isNotSameAs(victim);
    assertThat(savedMember().getEmail()).isNull();
    assertThat(victim.getFirebaseUid()).isNull();
  }

  @Test
  void kakaoProfileEmailNeverSelectsAMember() {
    Member victim = member(SocialPlatform.KAKAO, VICTIM_EMAIL, "kakao:1");
    lenient().when(memberRepository.findByEmail(VICTIM_EMAIL)).thenReturn(Optional.of(victim));
    givenToken("custom", "kakao:999", null, false, Map.of());

    authService.login(request("kakao", null, VICTIM_EMAIL));

    assertThat(savedMember()).isNotSameAs(victim);
  }

  @Test
  void providerComesFromTheTokenNotTheRequest() {
    Member appleMember = member(SocialPlatform.APPLE, VICTIM_EMAIL, null);
    when(memberRepository.findByEmail(VICTIM_EMAIL)).thenReturn(Optional.of(appleMember));
    givenToken("google.com", "google-uid", VICTIM_EMAIL, true, Map.of());

    assertThatThrownBy(() -> authService.login(request("apple.com", null, null)))
        .isInstanceOf(EmailAlreadyRegisteredException.class);
  }

  @Test
  void unverifiedTokenEmailIsRejected() {
    lenient().when(memberRepository.findByEmail(VICTIM_EMAIL))
        .thenReturn(Optional.of(member(SocialPlatform.GOOGLE, VICTIM_EMAIL, null)));
    givenToken("google.com", "attacker-uid", VICTIM_EMAIL, false, Map.of());

    assertThatThrownBy(() -> authService.login(request("google.com", null, null)))
        .isInstanceOf(CustomException.class);
    verify(memberRepository, never()).save(any(Member.class));
  }

  @Test
  void otherSignInProvidersAreRejected() {
    givenToken("password", "some-uid", VICTIM_EMAIL, true, Map.of());

    assertThatThrownBy(() -> authService.login(request("google.com", null, null)))
        .isInstanceOf(CustomException.class);
    verify(memberRepository, never()).save(any(Member.class));
  }

  @Test
  void customTokenWithoutKakaoUidIsRejected() {
    givenToken("custom", "someone-else", null, false, Map.of());

    assertThatThrownBy(() -> authService.login(request("kakao", null, null)))
        .isInstanceOf(CustomException.class);
    verify(memberRepository, never()).save(any(Member.class));
  }

  @Test
  void verifiedEmailFromUnverifiedKakaoAppDoesNotTakeAnExistingMember() {
    Member victim = member(SocialPlatform.KAKAO, VICTIM_EMAIL, null);
    when(memberRepository.findByEmail(VICTIM_EMAIL)).thenReturn(Optional.of(victim));
    givenToken("custom", "kakao:999", null, false, kakaoClaims(VICTIM_EMAIL, false));

    assertThatThrownBy(() -> authService.login(request("kakao", null, null)))
        .isInstanceOf(EmailAlreadyRegisteredException.class);
    assertThat(victim.getFirebaseUid()).isNull();
  }

  // ===== 기존 회원 호환 =====

  @Test
  void kakaoMemberWithFirebaseUidLogsInWithoutAnyEmail() {
    Member existing = member(SocialPlatform.KAKAO, "me@example.com", "kakao:1");
    when(memberRepository.findByFirebaseUid("kakao:1")).thenReturn(Optional.of(existing));
    givenToken("custom", "kakao:1", null, false, Map.of());

    authService.login(request("kakao", null, null));

    assertThat(savedMember()).isSameAs(existing);
  }

  @Test
  void legacyKakaoMemberIsMatchedByVerifiedEmailAndBound() {
    Member legacy = member(SocialPlatform.KAKAO, "me@example.com", null);
    when(memberRepository.findByEmail("me@example.com")).thenReturn(Optional.of(legacy));
    givenToken("custom", "kakao:1", null, false, kakaoClaims("me@example.com", true));

    authService.login(request("kakao", null, null));

    assertThat(savedMember()).isSameAs(legacy);
    assertThat(legacy.getFirebaseUid()).isEqualTo("kakao:1");
  }

  @Test
  void uidMatchedMemberKeepsItsStoredEmail() {
    Member existing = member(SocialPlatform.KAKAO, "stored@example.com", "kakao:1");
    when(memberRepository.findByFirebaseUid("kakao:1")).thenReturn(Optional.of(existing));
    givenToken("custom", "kakao:1", null, false, kakaoClaims("changed@example.com", true));

    authService.login(request("kakao", null, null));

    assertThat(existing.getEmail()).isEqualTo("stored@example.com");
  }

  @Test
  void uidMatchedMemberWithoutEmailGetsTheVerifiedOne() {
    Member existing = member(SocialPlatform.KAKAO, null, "kakao:1");
    when(memberRepository.findByFirebaseUid("kakao:1")).thenReturn(Optional.of(existing));
    givenToken("custom", "kakao:1", null, false, kakaoClaims("me@example.com", true));

    authService.login(request("kakao", null, null));

    assertThat(existing.getEmail()).isEqualTo("me@example.com");
  }

  @Test
  void newKakaoSignUpStoresVerifiedEmail() {
    givenToken("custom", "kakao:2", null, false, kakaoClaims("new@example.com", false));

    authService.login(request("kakao", "spoofed@example.com", null));

    assertThat(savedMember().getEmail()).isEqualTo("new@example.com");
    assertThat(savedMember().getFirebaseUid()).isEqualTo("kakao:2");
  }

  @Test
  void googleAndAppleMembersLogInByVerifiedTokenEmail() {
    for (SocialPlatform platform : List.of(SocialPlatform.GOOGLE, SocialPlatform.APPLE)) {
      String providerId = platform == SocialPlatform.GOOGLE ? "google.com" : "apple.com";
      Member existing = member(platform, providerId + "@example.com", null);
      when(memberRepository.findByEmail(providerId + "@example.com")).thenReturn(Optional.of(existing));
      givenToken(providerId, "uid-" + providerId, providerId + "@example.com", true, Map.of());

      assertThat(authService.login(request(providerId, null, null)).getIsFirstLogin()).isFalse();
      assertThat(existing.getFirebaseUid()).isNull();
    }
  }

  @Test
  void oldAppOidcKakaoIsMatchedByProviderIdentity() {
    Member existing = member(SocialPlatform.KAKAO, "me@example.com", "kakao:1234");
    lenient().when(memberRepository.findByFirebaseUid("kakao:1234")).thenReturn(Optional.of(existing));
    givenToken("oidc.kakao", "random-firebase-uid", null, false, Map.of(),
        Map.of("oidc.kakao", List.of("1234")));

    authService.login(request("oidc.kakao", null, null));

    assertThat(savedMember()).isSameAs(existing);
    assertThat(existing.getFirebaseUid()).isEqualTo("kakao:1234");
  }

  @Test
  void oldAppOidcKakaoWithUnverifiedEmailOfAMemberDoesNotCreateADuplicate() {
    when(memberRepository.findByEmail("me@example.com"))
        .thenReturn(Optional.of(member(SocialPlatform.KAKAO, "me@example.com", null)));
    givenToken("oidc.kakao", "random-firebase-uid", "me@example.com", false, Map.of(),
        Map.of("oidc.kakao", List.of("1234")));

    assertThatThrownBy(() -> authService.login(request("oidc.kakao", null, null)))
        .isInstanceOf(CustomException.class);
    verify(memberRepository, never()).save(any(Member.class));
  }

  // ===== 헬퍼 =====

  private Member savedMember() {
    ArgumentCaptor<Member> savedMemberCaptor = ArgumentCaptor.forClass(Member.class);
    verify(memberRepository, org.mockito.Mockito.atLeastOnce()).save(savedMemberCaptor.capture());
    return savedMemberCaptor.getValue();
  }

  private Member member(SocialPlatform platform, String email, String firebaseUid) {
    return Member.builder()
        .memberId(UUID.randomUUID())
        .socialPlatform(platform)
        .email(email)
        .firebaseUid(firebaseUid)
        .role(Role.ROLE_USER)
        .accountStatus(AccountStatus.ACTIVE_ACCOUNT)
        .isFirstLogin(false)
        .build();
  }

  private Map<String, Object> kakaoClaims(String email, boolean isKakaoAppVerified) {
    return Map.of("kakaoEmail", email, "kakaoAppVerified", isKakaoAppVerified);
  }

  private void givenToken(String signInProvider, String uid, String email, boolean isEmailVerified,
      Map<String, Object> customClaims) {
    givenToken(signInProvider, uid, email, isEmailVerified, customClaims, Map.of());
  }

  private void givenToken(String signInProvider, String uid, String email, boolean isEmailVerified,
      Map<String, Object> customClaims, Map<String, Object> identities) {
    FirebaseToken firebaseToken = mock(FirebaseToken.class);
    Map<String, Object> claims = new HashMap<>(customClaims);
    claims.put("firebase", Map.of("sign_in_provider", signInProvider, "identities", identities));
    lenient().when(firebaseToken.getClaims()).thenReturn(claims);
    lenient().when(firebaseToken.getUid()).thenReturn(uid);
    lenient().when(firebaseToken.getEmail()).thenReturn(email);
    lenient().when(firebaseToken.isEmailVerified()).thenReturn(isEmailVerified);
    when(firebaseTokenVerifier.verify("id-token")).thenReturn(firebaseToken);
  }

  private LoginRequest request(String providerId, String email, String profileEmail) {
    return LoginRequest.builder()
        .firebaseIdToken("id-token")
        .providerId(providerId)
        .email(email)
        .profile(profileEmail == null ? null : new LoginProfile(profileEmail, null, null))
        .build();
  }
}
