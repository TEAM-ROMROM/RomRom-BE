package com.romrom.auth.service;

import com.google.firebase.auth.FirebaseToken;
import com.romrom.auth.dto.KakaoTokenClaims;
import com.romrom.auth.dto.LoginIdentity;
import com.romrom.common.constant.SocialPlatform;
import com.romrom.common.exception.CustomException;
import com.romrom.common.exception.ErrorCode;
import java.util.List;
import java.util.Map;
import org.springframework.util.StringUtils;

/**
 * 로그인 신원 결정: 검증된 토큰 값만 사용 (요청 본문의 provider·email 미사용)
 * sign-in provider 4개: google.com, apple.com, custom(카카오), oidc.kakao(옛 앱 카카오)
 */
final class LoginIdentityResolver {

  // Firebase uid 접두사: kakao:{카카오회원번호}
  static final String KAKAO_UID_PREFIX = "kakao:";
  private static final String OIDC_KAKAO_PROVIDER = "oidc.kakao";

  private LoginIdentityResolver() {
  }

  static LoginIdentity resolve(FirebaseToken firebaseToken) {
    Map<?, ?> firebaseClaim = asMap(firebaseToken.getClaims().get("firebase"));
    String signInProvider = String.valueOf(firebaseClaim.get("sign_in_provider"));
    return switch (signInProvider) {
      case "google.com" -> verifiedEmailIdentity(SocialPlatform.GOOGLE, firebaseToken);
      case "apple.com" -> verifiedEmailIdentity(SocialPlatform.APPLE, firebaseToken);
      case "custom" -> kakaoCustomTokenIdentity(firebaseToken);
      case OIDC_KAKAO_PROVIDER -> oidcKakaoIdentity(firebaseToken, asMap(firebaseClaim.get("identities")));
      default -> throw new CustomException(ErrorCode.INVALID_SOCIAL_PLATFORM);
    };
  }

  // 구글·애플: 인증된 이메일 필수 (클라이언트가 바꾼 계정 이메일은 email_verified=false)
  private static LoginIdentity verifiedEmailIdentity(SocialPlatform socialPlatform, FirebaseToken firebaseToken) {
    if (!StringUtils.hasText(firebaseToken.getEmail()) || !firebaseToken.isEmailVerified()) {
      throw new CustomException(ErrorCode.INVALID_SOCIAL_MEMBER_INFO);
    }
    return new LoginIdentity(socialPlatform, firebaseToken.getEmail(), true, null, null, List.of());
  }

  // 카카오 Custom Token: uid·claim 모두 서버가 발급 시 결정
  private static LoginIdentity kakaoCustomTokenIdentity(FirebaseToken firebaseToken) {
    String kakaoFirebaseUid = firebaseToken.getUid();
    if (!kakaoFirebaseUid.startsWith(KAKAO_UID_PREFIX)) {
      throw new CustomException(ErrorCode.INVALID_SOCIAL_PLATFORM);
    }
    Map<String, Object> claims = firebaseToken.getClaims();
    String kakaoEmail = claims.get(KakaoTokenClaims.KAKAO_EMAIL) instanceof String email ? email : null;
    boolean isKakaoAppVerified = Boolean.TRUE.equals(claims.get(KakaoTokenClaims.IS_KAKAO_APP_VERIFIED));
    return new LoginIdentity(SocialPlatform.KAKAO, kakaoEmail, isKakaoAppVerified, null,
        kakaoFirebaseUid, List.of(kakaoFirebaseUid));
  }

  // 옛 앱(1.10.81 미만) OIDC: identities의 카카오 회원번호는 클라이언트가 바꿀 수 없음
  private static LoginIdentity oidcKakaoIdentity(FirebaseToken firebaseToken, Map<?, ?> identities) {
    if (!(identities.get(OIDC_KAKAO_PROVIDER) instanceof List<?> kakaoIds) || kakaoIds.isEmpty()) {
      throw new CustomException(ErrorCode.INVALID_SOCIAL_MEMBER_INFO);
    }
    String kakaoFirebaseUid = KAKAO_UID_PREFIX + kakaoIds.get(0);
    String tokenEmail = firebaseToken.getEmail();
    boolean isEmailVerified = tokenEmail != null && firebaseToken.isEmailVerified();
    return new LoginIdentity(SocialPlatform.KAKAO,
        isEmailVerified ? tokenEmail : null, isEmailVerified, isEmailVerified ? null : tokenEmail,
        kakaoFirebaseUid, List.of(kakaoFirebaseUid, firebaseToken.getUid()));
  }

  private static Map<?, ?> asMap(Object claimValue) {
    return claimValue instanceof Map<?, ?> claimMap ? claimMap : Map.of();
  }
}
