package com.romrom.web.controller.api;

import com.romrom.auth.dto.AppleRevokeRequest;
import com.romrom.auth.dto.AuthRequest;
import com.romrom.auth.dto.AuthResponse;
import com.romrom.auth.dto.CustomUserDetails;
import com.romrom.auth.dto.KakaoFirebaseTokenRequest;
import com.romrom.auth.dto.KakaoFirebaseTokenResponse;
import com.romrom.auth.dto.LoginRequest;
import com.romrom.common.dto.Author;
import io.swagger.v3.oas.annotations.Operation;
import me.suhsaechan.suhapilog.annotation.ApiChangeLog;
import me.suhsaechan.suhapilog.annotation.ApiChangeLogs;
import org.springframework.http.ResponseEntity;

public interface AuthControllerDocs {

  @ApiChangeLogs({
      @ApiChangeLog(date = "2026.11.03", author = Author.SUHSAECHAN, issueNumber = 844, description = "IP당 분당 30회 초과 시 429(TOO_MANY_REQUESTS) 응답 추가"),
      @ApiChangeLog(date = "2026.06.09", author = Author.BAEKJIHOON, issueNumber = 777, description = "카카오 Custom Token 로그인 시 email fallback 추가 (Firebase ID Token에 email 미포함 문제 해결)"),
      @ApiChangeLog(date = "2026.06.05", author = Author.BAEKJIHOON, issueNumber = 777, description = "카카오 Custom Token 방식 로그인 지원 추가 (providerId: kakao)"),
      @ApiChangeLog(date = "2026.03.27", author = Author.SUHSAECHAN, issueNumber = 605, description = "동일 이메일 다른 소셜 플랫폼 로그인 시 409 에러 응답 추가"),
      @ApiChangeLog(date = "2026.03.05", author = Author.WISEUNGJAE, issueNumber = 561, description = "Firebase Authentication 기반 통합 로그인으로 전환, 기존 /sign-in 제거"),
      @ApiChangeLog(date = "2026.01.13", author = Author.WISEUNGJAE, issueNumber = 446, description = "회원가입 시 알림수신여부 false로 초기화"),
      @ApiChangeLog(date = "2025.04.07", author = Author.WISEUNGJAE, issueNumber = 90, description = "소셜 로그인 시 nickname 제거 후 랜덤 닉네임 지정"),
      @ApiChangeLog(date = "2025.02.23", author = Author.SUHSAECHAN, issueNumber = 32, description = "member isFirstLogin Transient 추가"),
      @ApiChangeLog(date = "2025.02.14", author = Author.BAEKJIHOON, issueNumber = 31, description = "소셜로그인 방식 변경에따른 로그인 api 파라미터 값 수정"),
      @ApiChangeLog(date = "2025.02.10", author = Author.SUHSAECHAN, issueNumber = 15, description = "엔드포인트 주소 대문자 삭제, signIn -> signin, JWT 화이트리스트 추가"),
      @ApiChangeLog(date = "2025.02.10", author = Author.SUHSAECHAN, issueNumber = 15, description = "OAuth 관련 토큰 로직 생성"),
      @ApiChangeLog(date = "2025.02.10", author = Author.SUHSAECHAN, issueNumber = 12, description = "기본 로그인 기능 구현"),
  })
  @Operation(
      summary = "Firebase 통합 로그인",
      description = """
      ## 인증(JWT): **불필요**

      ## 요청 파라미터 (LoginRequest)
      - **`firebaseIdToken`**: Flutter Firebase Authentication에서 발급된 ID Token
      - **`providerId`**: 보내도 서버에서 미사용 (플랫폼은 검증된 토큰의 sign-in provider로 결정)
      - **`email`**: 보내도 서버에서 미사용
      - **`profile.email`**: 소셜 로그인 이메일 (서버에서 미사용)
      - **`profile.displayName`**: 소셜 로그인 닉네임 (서버에서 미사용, 랜덤 생성)
      - **`profile.photoUrl`**: 소셜 로그인 프로필 이미지 URL
      - **`client.platform`**: 플랫폼 (ios, android)
      - **`client.appVersion`**: 앱 버전
      - **`client.deviceModel`**: 기기 모델명
      - **`client.locale`**: 로케일

      ## 반환값 (AuthResponse)
      - **`accessToken`**: 발급된 AccessToken
      - **`refreshToken`**: 발급된 RefreshToken
      - **`isFirstLogin`**: 최초 로그인 여부
      - **`isFirstItemPosted`**: 첫 물품 등록 여부
      - **`isItemCategorySaved`**: 선호 카테고리 저장 여부
      - **`isMemberLocationSaved`**: 위치 저장 여부
      - **`isMarketingInfoAgreed`**: 마케팅 정보 수신 동의 여부
      - **`isRequiredTermsAgreed`**: 필수 이용약관 동의 여부

      ## 특이사항
      - Google/Apple: Firebase 토큰의 인증된 email만 사용
      - Kakao: 토큰 발급 때 서버가 카카오에 확인해 넣은 값만 사용 (요청 email 미사용)
      - 닉네임은 서버에서 랜덤으로 생성합니다

      ## 에러코드
      - **`TOO_MANY_REQUESTS`** (429): IP당 분당 30회 초과. `Retry-After` 헤더(초) 포함
      - **`INVALID_FIREBASE_TOKEN`**: 유효하지 않은 Firebase 인증 토큰입니다.
      - **`EXPIRED_FIREBASE_TOKEN`**: 만료된 Firebase 인증 토큰입니다.
      - **`INVALID_SOCIAL_PLATFORM`**: 지원하지 않는 소셜 로그인 제공자입니다.
      - **`EMAIL_ALREADY_REGISTERED`**: 이미 다른 소셜 플랫폼으로 가입된 이메일입니다. (409 + EmailAlreadyRegisteredResponse: errorCode, registeredSocialPlatform)
      """
  )
  ResponseEntity<AuthResponse> login(LoginRequest request);

  @ApiChangeLogs({
      @ApiChangeLog(date = "2026.11.03", author = Author.SUHSAECHAN, issueNumber = 844, description = "IP당 분당 60회 초과 시 429(TOO_MANY_REQUESTS) 응답 추가"),
      @ApiChangeLog(date = "2026.04.02", author = Author.BAEKJIHOON, issueNumber = 617, description = "RT 재발급 추가 (Refresh Token Rotation)"),
      @ApiChangeLog(date = "2025.02.15", author = Author.BAEKJIHOON, issueNumber = 30, description = "엑세스 토큰 재발급 init"),
  })
  @Operation(
      summary = "accessToken 재발급",
      description = """
      ## 인증(JWT): **불필요**

      ## 요청 파라미터 (AuthRequest)
      - **`refreshToken`**: 리프레시 토큰


      ## 반환값 (AuthResponse)
      - **`accessToken`**: 재발급된 AccessToken
      - **`refreshToken`**: 재발급된 RefreshToken
      - **`isFirstLogin`**: 최초 로그인 여부
      - **`isFirstItemPosted`**: 첫 물품 등록 여부
      - **`isItemCategorySaved`**: 선호 카테고리 저장 여부
      - **`isMemberLocationSaved`**: 위치 저장 여부
      - **`isMarketingInfoAgreed`**: 마케팅 정보 수신 동의 여부
      - **`isRequiredTermsAgreed`**: 필수 이용약관 동의 여부

      ## 에러코드
      - **`TOO_MANY_REQUESTS`** (429): IP당 분당 60회 초과. `Retry-After` 헤더(초) 포함
      - **`REFRESH_TOKEN_NOT_FOUND`**: 리프레시 토큰을 찾을 수 없습니다.
      - **`INVALID_REFRESH_TOKEN`**: 유효하지 않은 리프레시 토큰입니다.
      - **`EXPIRED_REFRESH_TOKEN`**: 만료된 리프레시 토큰입니다.
      - **`MEMBER_NOT_FOUND`**: 회원 정보를 찾을 수 없습니다.
      - **`SUSPENDED_MEMBER`**: 정지된 회원입니다. (403 + SuspendedMemberResponse)
      """
  )
  ResponseEntity<AuthResponse> reissue(AuthRequest request);

  @ApiChangeLogs({
      @ApiChangeLog(date = "2026.11.05", author = Author.SUHSAECHAN, issueNumber = 874, description = "선택 필드 fcmToken 추가: 전달 시 이 기기 FCM 토큰 삭제"),
      @ApiChangeLog(date = "2025.02.17", author = Author.BAEKJIHOON, issueNumber = 30, description = "로그아웃 시 엑세스 토큰 블랙리스트 & 리프레시토큰 삭제"),
  })
  @Operation(
      summary = "로그아웃",
      description = """
      ## 인증(JWT): **필요**
      
      ## 요청 파라미터 (AuthRequest)
      - **`accessToken`**: 엑세스 토큰
      - **`refreshToken`**: 리프레시 토큰
      - **`fcmToken`** (선택): 이 기기의 FCM 토큰. 전달하면 로그인 회원 소유의 해당 토큰 행만 삭제 (미전달 시 토큰 유지)
      
      ## 반환값
      - 성공 시 상태코드 200 (OK)와 빈 응답 본문
      
      ## 동작 설명
      - 액세스 토큰을 블랙리스트에 등록하여 무효화 처리
      - Redis에 저장된 리프레시 토큰 삭제
      - `fcmToken` 전달 시 해당 토큰 삭제 (로그아웃한 기기에 푸시가 가지 않음, 삭제 실패해도 로그아웃은 성공)
      
      ## 에러코드
      - **`INVALID_TOKEN`**: 유효하지 않은 토큰입니다.
      - **`UNAUTHORIZED`**: 인증이 필요한 요청입니다.
      """
  )
  ResponseEntity<Void> logout(
      CustomUserDetails customUserDetails,
      AuthRequest request);

  @ApiChangeLogs({
      @ApiChangeLog(date = "2026.11.03", author = Author.SUHSAECHAN, issueNumber = 844, description = "IP당 분당 30회 초과 시 429(TOO_MANY_REQUESTS) 응답 추가"),
      @ApiChangeLog(date = "2026.06.05", author = Author.BAEKJIHOON, issueNumber = 777, description = "기존 카카오 회원 매칭을 위한 email 필드 추가 및 pre-matching 로직 적용"),
      @ApiChangeLog(date = "2026.06.05", author = Author.BAEKJIHOON, issueNumber = 777, description = "카카오 Firebase Custom Token 발급 API 신규 추가"),
  })
  @Operation(
      summary = "카카오 Firebase Custom Token 발급",
      description = """
      ## 인증(JWT): **불필요**

      ## 요청 파라미터 (KakaoFirebaseTokenRequest)
      - **`accessToken`**: 카카오 SDK에서 발급된 accessToken
      - **`email`**: 보내도 서버에서 미사용

      ## 반환값 (KakaoFirebaseTokenResponse)
      - **`customToken`**: Firebase signInWithCustomToken()에 사용할 Custom Token

      ## 동작 설명
      - 카카오 accessToken으로 카카오 사용자 정보(/v2/user/me)를 조회합니다
      - kakao:{카카오회원번호} 형식의 Firebase UID로 Custom Token을 발급합니다
      - 카카오 토큰의 발급 앱을 확인하고, 유효·인증된 카카오 email만 서버 claim에 기록합니다 (회원 조회·변경은 /login)
      - 발급된 Custom Token은 FE에서 Firebase signInWithCustomToken() 호출에 사용됩니다

      ## 에러코드
      - **`TOO_MANY_REQUESTS`** (429): IP당 분당 30회 초과. `Retry-After` 헤더(초) 포함
      - **`EMPTY_SOCIAL_AUTH_TOKEN`**: 카카오 AccessToken이 없습니다.
      - **`KAKAO_API_ERROR`**: 카카오 사용자 정보 조회에 실패하였습니다.
      - **`INVALID_SOCIAL_MEMBER_INFO`**: 카카오 회원 ID를 가져올 수 없습니다.
      - **`FIREBASE_CUSTOM_TOKEN_ISSUE_FAILED`**: Firebase Custom Token 발급에 실패하였습니다.
      """
  )
  ResponseEntity<KakaoFirebaseTokenResponse> issueKakaoFirebaseToken(KakaoFirebaseTokenRequest request);

  @ApiChangeLogs({
      @ApiChangeLog(date = "2026.12.24", author = Author.SUHSAECHAN, issueNumber = 933, description = "Apple 계정 연결 해제를 서버가 처리"),
  })
  @Operation(
      summary = "Apple 계정 연결 해제",
      description = """
      ## 인증(JWT): **필요**

      ## 요청 파라미터 (multipart/form-data)
      - **`authorizationCode`** (String, 필수): 재인증으로 받은 Apple authorization code

      ## 동작 설명
      - 서버가 code > refresh token 교환 > 토큰 취소 (탈퇴 직전에 호출)
      - 회원당 분당 10회 제한

      ## 에러코드
      - INVALID_REQUEST (400): authorizationCode 누락
      - APPLE_TOKEN_REVOKE_FAILED (502): Apple 호출 실패·서버 설정 누락
      - TOO_MANY_REQUESTS (429): 호출 제한 초과
      """
  )
  ResponseEntity<Void> revokeAppleToken(AppleRevokeRequest request);
}
