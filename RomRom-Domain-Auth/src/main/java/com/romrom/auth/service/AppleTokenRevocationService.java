package com.romrom.auth.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.romrom.common.exception.CustomException;
import com.romrom.common.exception.ErrorCode;
import io.jsonwebtoken.Jwts;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import okhttp3.FormBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * Apple 연결 해제: authorization code > refresh token 교환 > 토큰 취소
 * 서명 키는 서버만 보유 (앱 정책상 탈퇴 시 필수)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AppleTokenRevocationService {

  private static final String APPLE_AUDIENCE = "https://appleid.apple.com";
  private static final String APPLE_TOKEN_URL = APPLE_AUDIENCE + "/auth/token";
  private static final String APPLE_REVOKE_URL = APPLE_AUDIENCE + "/auth/revoke";
  private static final long CLIENT_SECRET_VALID_SECONDS = 300;

  private final OkHttpClient okHttpClient;
  private final ObjectMapper objectMapper;

  @Value("${apple.sign-in.team-id:}")
  private String teamId;
  @Value("${apple.sign-in.client-id:}")
  private String clientId;
  @Value("${apple.sign-in.key-id:}")
  private String keyId;
  @Value("${apple.sign-in.private-key:}")
  private String privateKeyPem;

  public void revoke(String authorizationCode) {
    // 요청·설정 확인
    if (!StringUtils.hasText(authorizationCode)) {
      throw new CustomException(ErrorCode.INVALID_REQUEST);
    }
    if (!StringUtils.hasText(teamId) || !StringUtils.hasText(clientId)
        || !StringUtils.hasText(keyId) || !StringUtils.hasText(privateKeyPem)) {
      log.warn("[apple revoke] apple.sign-in is not configured");
      throw new CustomException(ErrorCode.APPLE_TOKEN_REVOKE_FAILED);
    }

    String clientSecret = createClientSecret();

    // code > refresh token
    String refreshToken = readRefreshToken(callApple(APPLE_TOKEN_URL, new FormBody.Builder()
        .add("client_id", clientId)
        .add("client_secret", clientSecret)
        .add("code", authorizationCode)
        .add("grant_type", "authorization_code")
        .build()));

    // 토큰 취소
    callApple(APPLE_REVOKE_URL, new FormBody.Builder()
        .add("client_id", clientId)
        .add("client_secret", clientSecret)
        .add("token", refreshToken)
        .add("token_type_hint", "refresh_token")
        .build());
    log.info("[apple revoke] token revoked");
  }

  // Apple client secret (ES256 JWT)
  private String createClientSecret() {
    Instant now = Instant.now();
    return Jwts.builder()
        .header().keyId(keyId).and()
        .issuer(teamId)
        .issuedAt(Date.from(now))
        .expiration(Date.from(now.plusSeconds(CLIENT_SECRET_VALID_SECONDS)))
        .audience().add(APPLE_AUDIENCE).and()
        .subject(clientId)
        .signWith(readPrivateKey(), Jwts.SIG.ES256)
        .compact();
  }

  // PEM(한 줄·리터럴 \n 허용) > PKCS8 개인키
  private PrivateKey readPrivateKey() {
    String encodedKey = privateKeyPem
        .replace("\\n", "")
        .replaceAll("-----(BEGIN|END) PRIVATE KEY-----", "")
        .replaceAll("\\s", "");
    try {
      return KeyFactory.getInstance("EC")
          .generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(encodedKey)));
    } catch (GeneralSecurityException | IllegalArgumentException keyException) {
      log.warn("[apple revoke] private key is not readable : {}", keyException.getClass().getSimpleName());
      throw new CustomException(ErrorCode.APPLE_TOKEN_REVOKE_FAILED);
    }
  }

  private String readRefreshToken(String tokenResponseBody) {
    try {
      String refreshToken = objectMapper.readTree(tokenResponseBody).path("refresh_token").asText();
      if (!StringUtils.hasText(refreshToken)) {
        log.warn("[apple revoke] refresh token is missing in response");
        throw new CustomException(ErrorCode.APPLE_TOKEN_REVOKE_FAILED);
      }
      return refreshToken;
    } catch (IOException parseException) {
      log.warn("[apple revoke] token response is not readable");
      throw new CustomException(ErrorCode.APPLE_TOKEN_REVOKE_FAILED);
    }
  }

  private String callApple(String appleUrl, FormBody form) {
    Request appleRequest = new Request.Builder().url(appleUrl).post(form).build();
    try (Response appleResponse = okHttpClient.newCall(appleRequest).execute()) {
      if (!appleResponse.isSuccessful() || appleResponse.body() == null) {
        log.warn("[apple revoke] apple rejected : status={}", appleResponse.code());
        throw new CustomException(ErrorCode.APPLE_TOKEN_REVOKE_FAILED);
      }
      return appleResponse.body().string();
    } catch (IOException ioException) {
      log.warn("[apple revoke] apple call failed : {}", ioException.getClass().getSimpleName());
      throw new CustomException(ErrorCode.APPLE_TOKEN_REVOKE_FAILED);
    }
  }
}
