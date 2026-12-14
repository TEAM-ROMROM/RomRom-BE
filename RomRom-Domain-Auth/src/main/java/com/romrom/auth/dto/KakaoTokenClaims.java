package com.romrom.auth.dto;

/**
 * 서버가 카카오에 직접 확인해 Firebase Custom Token에 넣는 claim 이름 (발급 <-> 로그인 공용)
 */
public final class KakaoTokenClaims {

  // 카카오 회원번호
  public static final String KAKAO_ID = "kakaoId";
  // 카카오가 유효·인증됨으로 확인한 이메일 (없으면 claim 생략)
  public static final String KAKAO_EMAIL = "kakaoEmail";
  // 카카오 토큰이 우리 앱에서 발급됐는지 확인 여부 (false > 이메일로 기존 회원 연결 불가)
  public static final String IS_KAKAO_APP_VERIFIED = "kakaoAppVerified";

  private KakaoTokenClaims() {
  }
}
