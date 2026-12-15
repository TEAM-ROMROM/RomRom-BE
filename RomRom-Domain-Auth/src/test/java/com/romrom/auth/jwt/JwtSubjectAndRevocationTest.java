package com.romrom.auth.jwt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

import com.romrom.auth.dto.CustomUserDetails;
import com.romrom.auth.service.CustomUserDetailsService;
import com.romrom.common.constant.AccountStatus;
import com.romrom.common.constant.Role;
import com.romrom.common.exception.CustomException;
import com.romrom.member.entity.Member;
import com.romrom.member.repository.MemberRepository;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import java.time.LocalDateTime;
import java.util.Date;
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

class JwtSubjectAndRevocationTest {

  private static final String SECRET = "dGVzdC1zZWNyZXQta2V5LWZvci1qd3QtdW5pdC10ZXN0LTEyMzQ1Njc4OTA=";

  private final MemberRepository memberRepository = mock(MemberRepository.class);
  private final Map<String, Object> redisStore = new HashMap<>();
  private JwtUtil jwtUtil;

  @SuppressWarnings("unchecked")
  @BeforeEach
  void setUp() {
    RedisTemplate<String, Object> redisTemplate = mock(RedisTemplate.class);
    ValueOperations<String, Object> valueOperations = mock(ValueOperations.class);
    lenient().when(redisTemplate.opsForValue()).thenReturn(valueOperations);
    lenient().doAnswer(call -> redisStore.put(call.getArgument(0), call.getArgument(1)))
        .when(valueOperations).set(anyString(), any(), org.mockito.ArgumentMatchers.anyLong(), any(TimeUnit.class));
    lenient().when(valueOperations.get(anyString())).thenAnswer(call -> redisStore.get(call.<String>getArgument(0)));
    lenient().when(redisTemplate.hasKey(anyString())).thenAnswer(call -> redisStore.containsKey(call.<String>getArgument(0)));
    jwtUtil = new JwtUtil(new CustomUserDetailsService(memberRepository), redisTemplate);
    ReflectionTestUtils.setField(jwtUtil, "secretKey", SECRET);
    ReflectionTestUtils.setField(jwtUtil, "accessTokenExpTime", 600_000L);
    ReflectionTestUtils.setField(jwtUtil, "refreshTokenExpTime", 6_000_000L);
    ReflectionTestUtils.setField(jwtUtil, "issuer", "romrom");
  }

  private Member savedMember(String email) {
    Member member = Member.builder()
        .memberId(UUID.randomUUID())
        .email(email)
        .role(Role.ROLE_USER)
        .accountStatus(AccountStatus.ACTIVE_ACCOUNT)
        .build();
    member.setCreatedDate(LocalDateTime.now().minusDays(1));
    lenient().when(memberRepository.findById(member.getMemberId())).thenReturn(Optional.of(member));
    if (email != null) {
      lenient().when(memberRepository.findByEmail(email)).thenReturn(Optional.of(member));
    }
    return member;
  }

  private Member authenticatedMember(String token) {
    return ((CustomUserDetails) jwtUtil.getAuthentication(token).getPrincipal()).getMember();
  }

  // 이전 서버가 발급한 형식 (subject = email, sid 없음)
  private String legacyToken(String email, Date issuedAt) {
    return Jwts.builder()
        .subject(email)
        .claim("category", "access")
        .claim("username", email)
        .claim("role", Role.ROLE_USER)
        .issuedAt(issuedAt)
        .expiration(new Date(issuedAt.getTime() + 6_000_000L))
        .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(SECRET)))
        .compact();
  }

  @Test
  void subjectIsMemberIdAndMemberWithoutEmailAuthenticates() {
    Member member = savedMember(null);
    String accessToken = jwtUtil.createAccessToken(new CustomUserDetails(member));

    assertThat(jwtUtil.getClaims(accessToken).getSubject()).isEqualTo(member.getMemberId().toString());
    assertThat(authenticatedMember(accessToken)).isSameAs(member);
    assertThat(new CustomUserDetails(member).getName()).isEqualTo(member.getMemberId().toString());
  }

  @Test
  void legacyEmailTokenStillWorks() {
    Member member = savedMember("old@example.com");

    assertThat(authenticatedMember(legacyToken("old@example.com", new Date()))).isSameAs(member);
  }

  @Test
  void legacyEmailTokenDoesNotReachMemberCreatedAfterIssue() {
    Member laterMember = savedMember("reused@example.com");
    laterMember.setCreatedDate(LocalDateTime.now());
    String tokenOfFormerOwner = legacyToken("reused@example.com", new Date(System.currentTimeMillis() - 60_000));

    assertThatThrownBy(() -> jwtUtil.getAuthentication(tokenOfFormerOwner)).isInstanceOf(CustomException.class);
  }

  @Test
  void rotatedTokenKeepsSessionAndSessionRevocationRejectsWholeSession() {
    Member member = savedMember("a@example.com");
    CustomUserDetails userDetails = new CustomUserDetails(member);
    String loginRefresh = jwtUtil.createRefreshToken(userDetails);
    String rotatedRefresh = jwtUtil.createRefreshToken(userDetails, jwtUtil.getSessionId(loginRefresh));
    String otherDeviceRefresh = jwtUtil.createRefreshToken(userDetails);

    jwtUtil.revokeSession(rotatedRefresh);

    assertThat(jwtUtil.isRevoked(loginRefresh, member)).isTrue();
    assertThat(jwtUtil.isRevoked(rotatedRefresh, member)).isTrue();
    assertThat(jwtUtil.isRevoked(otherDeviceRefresh, member)).isFalse();
    assertThatThrownBy(() -> jwtUtil.getAuthentication(loginRefresh)).isInstanceOf(CustomException.class);
  }

  @Test
  void memberRevocationRejectsEarlierTokensButNotLaterLogin() throws InterruptedException {
    Member member = savedMember("b@example.com");
    CustomUserDetails userDetails = new CustomUserDetails(member);
    String earlier = jwtUtil.createRefreshToken(userDetails);

    jwtUtil.revokeAllTokensOfMember(member.getMemberId());
    Thread.sleep(1_100); // JWT issuedAt 은 초 단위
    String later = jwtUtil.createRefreshToken(userDetails);

    assertThatThrownBy(() -> jwtUtil.getAuthentication(earlier)).isInstanceOf(CustomException.class);
    assertThat(authenticatedMember(later)).isSameAs(member);
  }

  @Test
  void suspendedMemberStillResolvesSoCallerCanAnswerSuspension() {
    Member member = savedMember("c@example.com");
    String token = jwtUtil.createAccessToken(new CustomUserDetails(member));
    jwtUtil.revokeAllTokensOfMember(member.getMemberId());
    member.setAccountStatus(AccountStatus.SUSPENDED_ACCOUNT);

    assertThat(authenticatedMember(token)).isSameAs(member);
  }

  @Test
  void erasedWithdrawnMemberIsRejectedWithoutAnyRedisMarker() {
    Member member = savedMember(null);
    String token = jwtUtil.createAccessToken(new CustomUserDetails(member));
    member.eraseWithdrawnPersonalData();
    member.setIsDeleted(true);
    member.setAccountStatus(AccountStatus.DELETE_ACCOUNT);

    assertThatThrownBy(() -> jwtUtil.getAuthentication(token)).isInstanceOf(CustomException.class);
  }

  @Test
  void legacyWithdrawnRowThatRejoinedStillWorks() {
    Member member = savedMember(null);
    member.setFirebaseUid("kakao:1");
    member.setIsDeleted(true);
    member.setAccountStatus(AccountStatus.DELETE_ACCOUNT);
    String token = jwtUtil.createAccessToken(new CustomUserDetails(member));

    assertThat(authenticatedMember(token)).isSameAs(member);
  }
}
