package com.romrom.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

import com.romrom.auth.dto.AuthRequest;
import com.romrom.auth.dto.AuthResponse;
import com.romrom.auth.dto.CustomUserDetails;
import com.romrom.auth.jwt.JwtUtil;
import com.romrom.common.constant.AccountStatus;
import com.romrom.common.constant.Role;
import com.romrom.common.exception.CustomException;
import com.romrom.common.exception.ErrorCode;
import com.romrom.member.entity.Member;
import com.romrom.member.repository.MemberRepository;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

class AuthServiceTokenLifecycleTest {

  private final MemberRepository memberRepository = mock(MemberRepository.class);
  private final Map<String, Object> redisStore = new HashMap<>();
  private JwtUtil jwtUtil;
  private AuthService authService;
  private Member member;

  @SuppressWarnings("unchecked")
  @BeforeEach
  void setUp() {
    RedisTemplate<String, Object> redisTemplate = mock(RedisTemplate.class);
    ValueOperations<String, Object> valueOperations = mock(ValueOperations.class);
    lenient().when(redisTemplate.opsForValue()).thenReturn(valueOperations);
    lenient().doAnswer(call -> redisStore.put(call.getArgument(0), call.getArgument(1)))
        .when(valueOperations).set(anyString(), any(), anyLong(), any(TimeUnit.class));
    lenient().when(valueOperations.get(anyString())).thenAnswer(call -> redisStore.get(call.<String>getArgument(0)));
    lenient().when(redisTemplate.hasKey(anyString())).thenAnswer(call -> redisStore.containsKey(call.<String>getArgument(0)));
    lenient().when(redisTemplate.delete(anyString())).thenAnswer(call -> redisStore.remove(call.<String>getArgument(0)) != null);

    jwtUtil = new JwtUtil(new CustomUserDetailsService(memberRepository), redisTemplate);
    ReflectionTestUtils.setField(jwtUtil, "secretKey", "dGVzdC1zZWNyZXQta2V5LWZvci1qd3QtdW5pdC10ZXN0LTEyMzQ1Njc4OTA=");
    ReflectionTestUtils.setField(jwtUtil, "accessTokenExpTime", 600_000L);
    ReflectionTestUtils.setField(jwtUtil, "refreshTokenExpTime", 6_000_000L);
    ReflectionTestUtils.setField(jwtUtil, "issuer", "romrom");
    authService = new AuthService(memberRepository, null, jwtUtil, redisTemplate, null, null, null);

    member = Member.builder()
        .memberId(UUID.randomUUID())
        .role(Role.ROLE_USER)
        .accountStatus(AccountStatus.ACTIVE_ACCOUNT)
        .build();
    member.setCreatedDate(LocalDateTime.now().minusDays(1));
    lenient().when(memberRepository.findById(member.getMemberId())).thenReturn(Optional.of(member));
  }

  private String newDeviceRefreshToken() {
    String refreshToken = jwtUtil.createRefreshToken(new CustomUserDetails(member));
    redisStore.put("RT:" + member.getMemberId(), refreshToken);
    return refreshToken;
  }

  private AuthResponse reissue(String refreshToken) {
    AuthRequest request = new AuthRequest();
    request.setRefreshToken(refreshToken);
    return authService.reissue(request);
  }

  private void logout(String refreshToken) {
    AuthRequest request = new AuthRequest();
    request.setMember(member);
    request.setAccessToken(jwtUtil.createAccessToken(new CustomUserDetails(member), jwtUtil.getSessionId(refreshToken)));
    request.setRefreshToken(refreshToken);
    authService.logout(request);
  }

  private void assertSessionExpired(String refreshToken) {
    assertThatThrownBy(() -> reissue(refreshToken))
        .isInstanceOfSatisfying(CustomException.class,
            rejected -> assertThat(rejected.getErrorCode()).isEqualTo(ErrorCode.EXPIRED_REFRESH_TOKEN));
  }

  @Test
  void loggedOutSessionCannotReissueWithAnyOfItsTokens() {
    String loginRefresh = newDeviceRefreshToken();
    String rotatedRefresh = reissue(loginRefresh).getRefreshToken();

    logout(rotatedRefresh);

    assertThatThrownBy(() -> reissue(rotatedRefresh)).isInstanceOf(CustomException.class);
    assertThatThrownBy(() -> reissue(loginRefresh)).isInstanceOf(CustomException.class);
  }

  @Test
  void otherDeviceKeepsReissuingAfterNewLoginAndOtherDeviceLogout() {
    String phoneRefresh = newDeviceRefreshToken();
    String tabletRefresh = newDeviceRefreshToken(); // 저장값(RT:)은 태블릿 것으로 덮임

    assertThat(reissue(phoneRefresh).getAccessToken()).isNotBlank();
    logout(tabletRefresh);
    assertThat(reissue(phoneRefresh).getAccessToken()).isNotBlank();
  }

  @Test
  void concurrentReissueWithSameTokenBothSucceed() {
    String refreshToken = newDeviceRefreshToken();

    assertThat(reissue(refreshToken).getAccessToken()).isNotBlank();
    assertThat(reissue(refreshToken).getAccessToken()).isNotBlank();
  }

  @Test
  void accessTokenCannotBeUsedAsRefreshToken() {
    String accessToken = jwtUtil.createAccessToken(new CustomUserDetails(member));

    assertThatThrownBy(() -> reissue(accessToken))
        .isInstanceOfSatisfying(CustomException.class,
            rejected -> assertThat(rejected.getErrorCode()).isEqualTo(ErrorCode.INVALID_REFRESH_TOKEN));
  }

  @Test
  void revokedMemberGetsSessionExpiredSoAppSignsOut() {
    String refreshToken = newDeviceRefreshToken();

    jwtUtil.revokeAllTokensOfMember(member.getMemberId());

    assertSessionExpired(refreshToken);
  }
}
