package com.romrom.auth.jwt;

import com.romrom.auth.service.CustomUserDetailsService;
import com.romrom.common.constant.AccountStatus;
import com.romrom.member.entity.Member;
import com.romrom.auth.dto.CustomUserDetails;
import com.romrom.common.exception.CustomException;
import com.romrom.common.exception.ErrorCode;
import com.romrom.common.util.LogMaskUtil;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.UnsupportedJwtException;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import io.jsonwebtoken.security.SignatureException;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDateTime;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import javax.crypto.SecretKey;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

@Component
@Slf4j
@RequiredArgsConstructor
public class JwtUtil {

  private final CustomUserDetailsService customUserDetailsService;
  private final RedisTemplate<String, Object> redisTemplate;

  @Value("${jwt.secret-key}")
  private String secretKey;

  @Value("${jwt.access-exp-time}")
  private Long accessTokenExpTime; // AccessToken 만료 시간

  @Value("${jwt.refresh-exp-time}")
  private Long refreshTokenExpTime; // RefreshToken 만료 시간

  @Value("${jwt.issuer}")
  private String issuer; // JWT 발급자

  private static final String ACCESS_CATEGORY = "access";
  private static final String REFRESH_CATEGORY = "refresh";
  private static final String BLACKLIST_PREFIX = "BL:";
  private static final String BLACKLIST_VALUE = "blacklisted";
  private static final String SESSION_ID_CLAIM = "sid";
  // 폐기된 로그인 세션 (로그아웃)
  private static final String REVOKED_SESSION_PREFIX = "JWT:REVOKED_SESSION:";
  // 회원 전체 폐기 시각(epoch 초): 이 시각까지 발급된 토큰 거부 (정지·탈퇴)
  private static final String MEMBER_REVOKED_AT_PREFIX = "JWT:MEMBER_REVOKED_AT:";
  public static final String REFRESH_KEY_PREFIX = "RT:";

  // 토큰에서 role 파싱
  public String getRole(String token) {
    return Jwts.parser()
        .verifyWith(getSignKey())
        .build()
        .parseSignedClaims(token)
        .getPayload()
        .get("role", String.class);
  }

  // 토큰 만료 여부 확인
  public Boolean isExpired(String token) {
    return Jwts.parser()
        .verifyWith(getSignKey())
        .build()
        .parseSignedClaims(token)
        .getPayload()
        .getExpiration()
        .before(new Date());
  }

  // Access/Refresh 토큰 여부
  public String getCategory(String token) {
    return Jwts.parser()
        .verifyWith(getSignKey())
        .build()
        .parseSignedClaims(token)
        .getPayload()
        .get("category", String.class);
  }

  /**
   * AccessToken 생성
   *
   * @param customUserDetails
   * @return
   */
  public String createAccessToken(CustomUserDetails customUserDetails) {
    return createAccessToken(customUserDetails, newSessionId());
  }

  public String createAccessToken(CustomUserDetails customUserDetails, String sessionId) {
    log.debug("엑세스 토큰 생성 중: 회원: {}", customUserDetails.getMemberId());
    return createToken(ACCESS_CATEGORY, customUserDetails, accessTokenExpTime, sessionId);
  }

  /**
   * RefreshToken 생성
   *
   * @param customUserDetails
   * @return
   */
  public String createRefreshToken(CustomUserDetails customUserDetails) {
    return createRefreshToken(customUserDetails, newSessionId());
  }

  public String createRefreshToken(CustomUserDetails customUserDetails, String sessionId) {
    log.debug("리프래시 토큰 생성 중: 회원: {}", customUserDetails.getMemberId());
    return createToken(REFRESH_CATEGORY, customUserDetails, refreshTokenExpTime, sessionId);
  }

  /**
   * JWT 토큰 생성 메서드
   *
   * @param customUserDetails 회원 상세 정보
   * @param expiredAt         만료 시간
   * @return 생성된 JWT 토큰
   */
  // subject = memberId (이메일 없는 회원 포함), sid = 로그인 세션 (재발급 때 유지)
  private String createToken(String category, CustomUserDetails customUserDetails, Long expiredAt, String sessionId) {

    return Jwts.builder()
        .subject(customUserDetails.getMemberId())
        .claim("category", category)
        .claim(SESSION_ID_CLAIM, sessionId)
        .claim("role", customUserDetails.getMember().getRole())
        .issuer(issuer)
        .issuedAt(new Date(System.currentTimeMillis()))
        .expiration(new Date(System.currentTimeMillis() + expiredAt))
        .signWith(getSignKey())
        .compact();
  }

  /**
   * JWT 토큰 유효성 검사
   *
   * @param token 검증할 JWT 토큰
   * @return 유효 여부
   */
  public boolean validateToken(String token) throws ExpiredJwtException {
    try {
      Jwts.parser()
          .verifyWith(getSignKey())
          .build()
          .parseSignedClaims(token);
      if (isTokenBlacklisted(token)) {
        log.warn("엑세스 토큰이 블랙리스트에 등록되어있습니다.");
        throw new CustomException(ErrorCode.TOKEN_BLACKLISTED);
      }
      log.debug("JWT 토큰이 유효합니다.");
      return true;
    } catch (ExpiredJwtException e) {
      log.warn("JWT 토큰이 만료되었습니다: {}", e.getMessage());
      throw e; // 만료된 토큰 예외를 호출한 쪽으로 전달
    } catch (UnsupportedJwtException e) {
      log.warn("지원되지 않는 JWT 토큰입니다: {}", e.getMessage());
    } catch (MalformedJwtException e) {
      log.warn("형식이 잘못된 JWT 토큰입니다: {}", e.getMessage());
    } catch (SignatureException e) {
      log.warn("JWT 서명이 유효하지 않습니다: {}", e.getMessage());
    } catch (IllegalArgumentException e) {
      log.warn("JWT 토큰이 비어있거나 null입니다: {}", e.getMessage());
    }
    return false;
  }

  /**
   * API·소켓 인증용 검증: 유효성 + 액세스 토큰 여부 (리프레시 토큰으로 인증 불가)
   */
  public boolean validateAccessToken(String token) throws ExpiredJwtException {
    return validateToken(token) && ACCESS_CATEGORY.equals(getCategory(token));
  }

  /**
   * JWT 서명에 사용할 키 생성
   *
   * @return SecretKey 객체
   */
  private SecretKey getSignKey() {
    try {
      // Base64 문자열로부터 SecretKey를 생성
      byte[] keyBytes = Decoders.BASE64.decode(secretKey);
      return Keys.hmacShaKeyFor(keyBytes);
    } catch (IllegalArgumentException e) {
      log.error("비밀 키 생성 실패: {}", e.getMessage());
      throw e; // 예외 재발생
    }
  }

  /**
   * JWT 토큰에서 클레임 (Claims) 추출
   *
   * @param token JWT 토큰
   * @return 추출된 클레임
   */
  public Claims getClaims(String token) {
    return Jwts.parser()
        .verifyWith(getSignKey())
        .build()
        .parseSignedClaims(token)
        .getPayload();
  }

  /**
   * token의 남은 유효기간(밀리초)를 반환합니다.
   */
  public long getRemainingValidationMilliSecond(String token) {
    Claims claims = getClaims(token);
    Date expiration = claims.getExpiration();
    long nowMillis = System.currentTimeMillis();
    long remaining = expiration.getTime() - nowMillis;
    return remaining > 0 ? remaining : 0;
  }

  /**
   * 리프레시 토큰 만료 시간 반환
   *
   * @return 리프레시 토큰 만료 시간 (밀리초 단위)
   */
  public long getRefreshExpirationTime() {
    return refreshTokenExpTime;
  }

  /**
   * 리프레시 토큰 만료 날짜 반환
   *
   * @return 리프레시 토큰 만료 날짜
   */
  public LocalDateTime getRefreshExpiryDate() {
    return LocalDateTime.now().plusSeconds(refreshTokenExpTime / 1000);
  }

  /**
   * JWT 토큰에서 Authentication 객체 생성
   *
   * @param token JWT 토큰
   * @return Authentication 객체
   */
  /**
   * 토큰 > 회원 인증: subject 회원 조회 > 옛 email 토큰의 재사용 차단 > 폐기 확인
   * 정지 회원은 폐기 확인 생략 (호출부가 정지 응답)
   */
  public Authentication getAuthentication(String token) {
    Claims claims = getClaims(token);
    CustomUserDetails userDetails = customUserDetailsService.loadUserByUsername(claims.getSubject());
    Member member = userDetails.getMember();
    // 탈퇴 비식별된 행: Redis 폐기 표시와 무관하게 DB 상태만으로 거부
    if (member.wasErasedAfterWithdrawal()) {
      log.warn("[jwt] rejected : withdrawn member, memberId={}", member.getMemberId());
      throw new CustomException(ErrorCode.TOKEN_BLACKLISTED);
    }
    if (isIssuedBeforeMemberCreated(claims, member)) {
      log.warn("[jwt] rejected 404 : legacy token issued before member was created, memberId={}", member.getMemberId());
      throw new CustomException(ErrorCode.MEMBER_NOT_FOUND);
    }
    if (member.getAccountStatus() != AccountStatus.SUSPENDED_ACCOUNT && isRevoked(claims, member)) {
      throw new CustomException(ErrorCode.TOKEN_BLACKLISTED);
    }
    return new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());
  }

  // 옛 email 토큰: 탈퇴 후 같은 이메일로 새로 만든 회원에게 이어지지 않게 (issuedAt 은 초 단위)
  private boolean isIssuedBeforeMemberCreated(Claims claims, Member member) {
    if (claims.getSubject().equals(String.valueOf(member.getMemberId())) || member.getCreatedDate() == null) {
      return false;
    }
    Instant memberCreatedAt = member.getCreatedDate().atZone(ZoneId.systemDefault()).toInstant();
    return memberCreatedAt.truncatedTo(ChronoUnit.SECONDS).isAfter(claims.getIssuedAt().toInstant());
  }

  public String getSessionId(String token) {
    return getClaims(token).get(SESSION_ID_CLAIM, String.class);
  }

  public String newSessionId() {
    return UUID.randomUUID().toString();
  }

  // 로그아웃: 같은 세션의 토큰 전체 폐기 (만료·형식 오류 토큰, sid 없는 옛 토큰은 무시)
  public void revokeSession(String token) {
    try {
      String sessionId = getSessionId(token);
      if (sessionId != null) {
        redisTemplate.opsForValue().set(
            REVOKED_SESSION_PREFIX + sessionId, BLACKLIST_VALUE, refreshTokenExpTime, TimeUnit.MILLISECONDS);
      }
    } catch (JwtException | IllegalArgumentException e) {
      log.debug("[jwt] session revoke skipped : {}", e.getClass().getSimpleName());
    }
  }

  // 회원의 지금까지 발급분 전체 폐기 (모든 기기)
  public void revokeAllTokensOfMember(UUID memberId) {
    redisTemplate.opsForValue().set(
        MEMBER_REVOKED_AT_PREFIX + memberId,
        String.valueOf(Instant.now().getEpochSecond()),
        refreshTokenExpTime,
        TimeUnit.MILLISECONDS);
  }

  public boolean isRevoked(String token, Member member) {
    return isRevoked(getClaims(token), member);
  }

  private boolean isRevoked(Claims claims, Member member) {
    String sessionId = claims.get(SESSION_ID_CLAIM, String.class);
    if (sessionId != null && Boolean.TRUE.equals(redisTemplate.hasKey(REVOKED_SESSION_PREFIX + sessionId))) {
      return true;
    }
    Object revokedAt = redisTemplate.opsForValue().get(MEMBER_REVOKED_AT_PREFIX + member.getMemberId());
    return revokedAt != null
        && claims.getIssuedAt().toInstant().getEpochSecond() <= Long.parseLong(revokedAt.toString());
  }

  public String extractAccessToken(HttpServletRequest request) {
    String authorizationHeader = request.getHeader("Authorization");
    if (authorizationHeader == null || !authorizationHeader.startsWith("Bearer ")) {
      log.error("엑세스 토큰이 담긴 헤더가 존재하지 않습니다.");
      throw new CustomException(ErrorCode.MISSING_AUTH_TOKEN);
    }
    return authorizationHeader.substring("Bearer ".length()).trim();
  }

  /**
   * 토큰을 비활성화 합니다
   *
   * @param accessToken 엑세스 토큰
   * @param refreshTokenKey redis에 저장된 리프레시 토큰 key
   */
  // 만료·형식 오류 토큰은 무시
  public void blacklistToken(String token) {
    try {
      blacklistAccessToken(token);
    } catch (JwtException | IllegalArgumentException e) {
      log.debug("[jwt] blacklist skipped : {}", e.getClass().getSimpleName());
    }
  }

  public void deactivateToken(String accessToken, String refreshTokenKey) {

    // accessToken 블랙리스트 등록
    if (isTokenBlacklisted(accessToken)) {
      log.warn("accessToken이 이미 블랙리스트에 등록되어있습니다.");
    } else {
      log.debug("accessToken을 블랙리스트에 등록합니다");
      blacklistAccessToken(accessToken);
    }

    // redis에 저장된 리프레시 토큰 삭제
    deleteRefreshToken(refreshTokenKey);
  }

  // accessToken을 블랙리스트에 등록합니다
  private void blacklistAccessToken(String accessToken) {
    String key = BLACKLIST_PREFIX + accessToken;
    redisTemplate.opsForValue().set(
        key,
        BLACKLIST_VALUE,
        getRemainingValidationMilliSecond(accessToken),
        TimeUnit.MILLISECONDS);
  }

  // 해당 토큰이 블랙리스트에 있는지 확인합니다
  private Boolean isTokenBlacklisted(String accessToken) {
    String key = BLACKLIST_PREFIX + accessToken;
    return redisTemplate.hasKey(key);
  }

  // redis에 저장된 리프레시 토큰을 삭제 (다른 기기 로그아웃으로 이미 없어도 진행)
  private void deleteRefreshToken(String key) {
    if (!Boolean.TRUE.equals(redisTemplate.delete(key))) {
      log.debug("리프레시 토큰을 찾을 수 없습니다.");
    }
  }
}
