package com.romrom.auth.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import com.romrom.auth.dto.KakaoFirebaseTokenRequest;
import com.romrom.auth.dto.KakaoFirebaseTokenResponse;
import com.romrom.auth.dto.KakaoTokenClaims;
import com.romrom.common.exception.CustomException;
import com.romrom.common.exception.ErrorCode;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
@Slf4j
@RequiredArgsConstructor
public class KakaoAuthService {

  private static final String KAKAO_USER_INFO_URL = "https://kapi.kakao.com/v2/user/me";
  private static final String KAKAO_TOKEN_INFO_URL = "https://kapi.kakao.com/v1/user/access_token_info";
  private static final String KAKAO_UID_PREFIX = "kakao:";

  private final OkHttpClient okHttpClient;
  private final ObjectMapper objectMapper;

  // 카카오 개발자 콘솔의 숫자 앱 ID (미설정 > 발급 앱 확인 생략, 이메일 연결 비활성)
  @Value("${kakao.app-id:}")
  private String kakaoAppId;

  /**
   * 카카오 accessToken으로 Firebase Custom Token 발급: 발급 앱 확인 > 카카오 회원정보 조회 > 서버 claim 기록
   * uid = "kakao:{카카오회원번호}" (요청 값 미사용), 회원 조회·변경 없음 (/login 담당)
   */
  public KakaoFirebaseTokenResponse issueFirebaseCustomToken(KakaoFirebaseTokenRequest request) {
    String kakaoAccessToken = request.getAccessToken();

    if (kakaoAccessToken == null || kakaoAccessToken.isBlank()) {
      throw new CustomException(ErrorCode.EMPTY_SOCIAL_AUTH_TOKEN);
    }

    boolean isKakaoAppVerified = verifyIssuingKakaoApp(kakaoAccessToken);
    JsonNode kakaoUserInfo = requestKakaoApi(KAKAO_USER_INFO_URL, kakaoAccessToken);
    long kakaoUserId = readKakaoUserId(kakaoUserInfo);

    Map<String, Object> serverClaims = new HashMap<>();
    serverClaims.put(KakaoTokenClaims.KAKAO_ID, String.valueOf(kakaoUserId));
    serverClaims.put(KakaoTokenClaims.IS_KAKAO_APP_VERIFIED, isKakaoAppVerified);
    readVerifiedEmail(kakaoUserInfo).ifPresent(email -> serverClaims.put(KakaoTokenClaims.KAKAO_EMAIL, email));

    String firebaseCustomToken = createFirebaseCustomToken(KAKAO_UID_PREFIX + kakaoUserId, serverClaims);

    log.debug("Firebase Custom Token 발급 완료: kakaoUserId={}", kakaoUserId);

    return KakaoFirebaseTokenResponse.builder()
        .customToken(firebaseCustomToken)
        .build();
  }

  // 토큰 발급 앱 확인: 다른 앱 토큰 > 거부, 앱 ID 미설정 > false (이메일 연결 비활성)
  private boolean verifyIssuingKakaoApp(String kakaoAccessToken) {
    if (!StringUtils.hasText(kakaoAppId)) {
      log.error("[kakao token] kakao.app-id is not set : issuing app unchecked, email linking disabled");
      return false;
    }
    String issuingAppId = requestKakaoApi(KAKAO_TOKEN_INFO_URL, kakaoAccessToken).path("app_id").asText();
    if (!kakaoAppId.trim().equals(issuingAppId)) {
      log.warn("[kakao token] rejected 400 : token issued for another app");
      throw new CustomException(ErrorCode.INVALID_SOCIAL_MEMBER_INFO);
    }
    return true;
  }

  private long readKakaoUserId(JsonNode kakaoUserInfo) {
    JsonNode kakaoUserIdNode = kakaoUserInfo.get("id");
    if (kakaoUserIdNode == null || !kakaoUserIdNode.canConvertToLong()) {
      log.error("카카오 사용자 정보에서 id 필드 없음");
      throw new CustomException(ErrorCode.INVALID_SOCIAL_MEMBER_INFO);
    }
    return kakaoUserIdNode.asLong();
  }

  // 카카오가 유효(is_email_valid)·인증(is_email_verified) 모두 확인한 이메일만
  private Optional<String> readVerifiedEmail(JsonNode kakaoUserInfo) {
    JsonNode kakaoAccount = kakaoUserInfo.path("kakao_account");
    boolean isEmailTrusted = kakaoAccount.path("is_email_valid").asBoolean(false)
        && kakaoAccount.path("is_email_verified").asBoolean(false);
    return isEmailTrusted
        ? Optional.ofNullable(kakaoAccount.path("email").textValue()).filter(StringUtils::hasText)
        : Optional.empty();
  }

  private JsonNode requestKakaoApi(String kakaoApiUrl, String kakaoAccessToken) {
    Request kakaoRequest = new Request.Builder()
        .url(kakaoApiUrl)
        .addHeader("Authorization", "Bearer " + kakaoAccessToken)
        .get()
        .build();

    try (Response kakaoResponse = okHttpClient.newCall(kakaoRequest).execute()) {
      if (!kakaoResponse.isSuccessful() || kakaoResponse.body() == null) {
        log.error("카카오 API 호출 실패: status={}", kakaoResponse.code());
        throw new CustomException(ErrorCode.KAKAO_API_ERROR);
      }
      return objectMapper.readTree(kakaoResponse.body().string());

    } catch (IOException ioException) {
      log.error("카카오 API 호출 중 IO 오류: {}", ioException.getMessage());
      throw new CustomException(ErrorCode.KAKAO_API_ERROR);
    }
  }

  /**
   * Firebase Admin SDK로 Custom Token 생성
   */
  private String createFirebaseCustomToken(String kakaoFirebaseUid, Map<String, Object> serverClaims) {
    try {
      return FirebaseAuth.getInstance().createCustomToken(kakaoFirebaseUid, serverClaims);
    } catch (FirebaseAuthException firebaseAuthException) {
      log.error("Firebase Custom Token 발급 실패: uid={}, code={}, message={}",
          kakaoFirebaseUid, firebaseAuthException.getAuthErrorCode(), firebaseAuthException.getMessage());
      throw new CustomException(ErrorCode.FIREBASE_CUSTOM_TOKEN_ISSUE_FAILED);
    }
  }
}
