package com.romrom.auth.dto;

import com.romrom.common.constant.SocialPlatform;
import java.util.List;

/**
 * 검증된 Firebase 토큰에서만 뽑은 로그인 신원
 *
 * @param socialPlatform        토큰의 sign-in provider 기준 플랫폼
 * @param verifiedEmail         인증된 이메일 (없으면 null)
 * @param canLinkByEmail        이메일로 기존 회원 연결 허용 여부
 * @param unverifiedEmail       미인증 이메일 (중복 계정 생성 차단용, 회원 연결에 사용 금지)
 * @param kakaoFirebaseUid      카카오 회원에 저장할 식별자 kakao:{회원번호} (카카오 외 null)
 * @param firebaseUidCandidates 기존 회원 조회용 식별자 (우선순위 순, 카카오 외 빈 목록)
 */
public record LoginIdentity(
    SocialPlatform socialPlatform,
    String verifiedEmail,
    boolean canLinkByEmail,
    String unverifiedEmail,
    String kakaoFirebaseUid,
    List<String> firebaseUidCandidates) {
}
