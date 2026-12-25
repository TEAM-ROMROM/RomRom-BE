package com.romrom.auth.service;

import static com.romrom.auth.jwt.JwtUtil.REFRESH_KEY_PREFIX;
import static com.romrom.common.util.CommonUtil.nvl;

import com.google.firebase.auth.FirebaseToken;
import com.romrom.auth.dto.AuthRequest;
import com.romrom.auth.dto.AuthResponse;
import com.romrom.auth.dto.CustomUserDetails;
import com.romrom.auth.dto.LoginIdentity;
import com.romrom.auth.dto.LoginRequest;
import com.romrom.auth.jwt.JwtUtil;
import com.romrom.common.constant.AccountStatus;
import com.romrom.common.constant.LoginResult;
import com.romrom.common.constant.Role;
import com.romrom.common.constant.SocialPlatform;
import com.romrom.common.exception.CustomException;
import com.romrom.common.exception.EmailAlreadyRegisteredException;
import com.romrom.common.exception.ErrorCode;
import com.romrom.common.exception.SuspendedMemberException;
import com.romrom.common.util.LogMaskUtil;
import com.romrom.member.entity.Member;
import com.romrom.member.entity.mongo.SanctionHistory;
import com.romrom.member.repository.MemberRepository;
import com.romrom.member.repository.mongo.SanctionHistoryRepository;
import com.romrom.member.service.LoginHistoryService;
import io.jsonwebtoken.ExpiredJwtException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import me.suhsaechan.suhnicknamegenerator.core.SuhRandomKit;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Slf4j
@RequiredArgsConstructor
public class AuthService {

  private final SuhRandomKit suhRandomKit = SuhRandomKit.builder().locale("ko").uuidLength(4).numberLength(4).build();

  // 강제 탈퇴 차단 시 앱에 보여줄 사유 (개인정보 없음)
  private static final String FORCE_WITHDRAW_BLOCK_REASON = "운영정책 위반으로 이용이 제한된 계정입니다.";

  private final MemberRepository memberRepository;
  private final SanctionHistoryRepository sanctionHistoryRepository;
  private final JwtUtil jwtUtil;
  private final RedisTemplate<String, Object> redisTemplate;
  private final FirebaseTokenVerifier firebaseTokenVerifier;
  private final LoginHistoryService loginHistoryService;
  private final ForceWithdrawLoginBlockService forceWithdrawLoginBlockService;
  private final RefreshTokenSessionStore refreshTokenSessionStore;

  /**
   * Firebase 통합 로그인: 토큰 검증 > 회원 조회·생성 > 플랫폼 검사 > 정지 확인(만료 시 자동 해제) > JWT 발급
   * 회원 저장·정지 해제는 한 트랜잭션 (부분 반영 방지)
   *
   * @param request firebaseIdToken, profile, client (providerId·email은 신원 판단에 미사용)
   */
  @Transactional
  public AuthResponse login(LoginRequest request) {
    LoginIdentity identity = LoginIdentityResolver.resolve(verifyFirebaseToken(request));
    SocialPlatform socialPlatform = identity.socialPlatform();
    log.debug("Firebase 로그인 시도: email={}, platform={}", LogMaskUtil.maskEmail(identity.verifiedEmail()), socialPlatform);

    // 강제 탈퇴 회원의 재가입·재로그인 차단 (정지 응답과 같은 형태)
    if (forceWithdrawLoginBlockService.isBlocked(identity)) {
      log.warn("[auth login] rejected 403 : force-withdrawn identifier, platform={}", socialPlatform);
      return buildForceWithdrawBlockedResponse();
    }

    Member member = findExistingMember(identity)
        .map(existingMember -> prepareExistingMemberLogin(existingMember, identity))
        .orElseGet(() -> buildNewMember(identity, request));
    memberRepository.save(member);

    // 정지 계정: 기간 만료면 자동 해제, 아니면 토큰 없이 정지 정보 반환
    if (member.getAccountStatus() == AccountStatus.SUSPENDED_ACCOUNT) {
      if (!isSuspensionExpired(member)) {
        return buildSuspendedLoginResponse(member, socialPlatform);
      }
      liftExpiredSuspension(member);
    }

    return issueLoginTokens(member, socialPlatform);
  }

  /**
   * Firebase ID Token 검증 (실패 시 memberId 미상이라 로그인 이력 기록 안 함)
   */
  private FirebaseToken verifyFirebaseToken(LoginRequest request) {
    try {
      return firebaseTokenVerifier.verify(request.getFirebaseIdToken());
    } catch (RuntimeException firebaseVerifyFailure) {
      log.warn("LoginHistory 기록 skip: Firebase 토큰 검증 실패로 memberId 미상. error={}", firebaseVerifyFailure.getMessage());
      throw firebaseVerifyFailure;
    }
  }

  /**
   * 기존 회원 조회: 카카오 식별자 > 인증된 이메일 (미인증 이메일의 회원이 있으면 중복 생성 차단)
   */
  private Optional<Member> findExistingMember(LoginIdentity identity) {
    for (String firebaseUid : identity.firebaseUidCandidates()) {
      Optional<Member> memberFoundByUid = memberRepository.findByFirebaseUid(firebaseUid);
      if (memberFoundByUid.isPresent()) {
        return memberFoundByUid;
      }
    }
    if (identity.verifiedEmail() != null) {
      return memberRepository.findByEmail(identity.verifiedEmail());
    }
    if (identity.unverifiedEmail() != null && memberRepository.findByEmail(identity.unverifiedEmail()).isPresent()) {
      log.warn("[auth login] rejected 400 : unverified email belongs to a member, platform={}", identity.socialPlatform());
      throw new CustomException(ErrorCode.INVALID_SOCIAL_MEMBER_INFO);
    }
    return Optional.empty();
  }

  /**
   * 기존 회원 로그인 준비: 플랫폼 일치 검사 > (카카오) 식별자 연결·빈 이메일 채움 > 첫 로그인 해제
   */
  private Member prepareExistingMemberLogin(Member existingMember, LoginIdentity identity) {
    SocialPlatform socialPlatform = identity.socialPlatform();
    if (existingMember.getSocialPlatform() != socialPlatform) {
      // 360 뷰: 소셜 플랫폼 불일치로 로그인 실패 기록
      loginHistoryService.recordFromCurrentRequest(
          existingMember.getMemberId(), socialPlatform, LoginResult.FAIL,
          "EmailAlreadyRegistered: existing=" + existingMember.getSocialPlatform());
      throw new EmailAlreadyRegisteredException(existingMember.getSocialPlatform());
    }
    if (socialPlatform == SocialPlatform.KAKAO) {
      linkKakaoFirebaseUid(existingMember, identity);
      fillEmptyEmail(existingMember, identity);
    }
    existingMember.setIsFirstLogin(false);
    return existingMember;
  }

  // 식별자가 다르면 이메일로 찾은 회원 > 앱 확인이 된 경우만 연결
  private void linkKakaoFirebaseUid(Member existingMember, LoginIdentity identity) {
    String storedFirebaseUid = existingMember.getFirebaseUid();
    if (storedFirebaseUid != null && identity.firebaseUidCandidates().contains(storedFirebaseUid)) {
      existingMember.setFirebaseUid(identity.kakaoFirebaseUid());
      return;
    }
    if (!identity.canLinkByEmail()) {
      log.warn("[auth login] rejected 409 : kakao app not verified, email link skipped memberId={}",
          existingMember.getMemberId());
      throw new EmailAlreadyRegisteredException(SocialPlatform.KAKAO);
    }
    if (storedFirebaseUid != null) {
      log.warn("[auth login] kakao uid replaced by verified email : memberId={}", existingMember.getMemberId());
    }
    existingMember.setFirebaseUid(identity.kakaoFirebaseUid());
  }

  // 저장된 이메일은 덮어쓰지 않음 (이메일 = JWT 식별자·회원 연결 키)
  private void fillEmptyEmail(Member existingMember, LoginIdentity identity) {
    String verifiedEmail = identity.verifiedEmail();
    if (verifiedEmail == null) {
      return;
    }
    if (existingMember.getEmail() == null) {
      if (identity.canLinkByEmail() && memberRepository.findByEmail(verifiedEmail).isEmpty()) {
        existingMember.setEmail(verifiedEmail);
      }
      return;
    }
    if (!existingMember.getEmail().equalsIgnoreCase(verifiedEmail)) {
      log.warn("[auth login] stored email differs from verified kakao email : memberId={}", existingMember.getMemberId());
    }
  }

  /**
   * 신규 회원 생성 (firebaseUid는 카카오만, 그 외 null)
   */
  private Member buildNewMember(LoginIdentity identity, LoginRequest request) {
    return Member.builder()
        .email(identity.verifiedEmail())
        .firebaseUid(identity.kakaoFirebaseUid())
        .nickname(suhRandomKit.nicknameWithNumber())
        .socialPlatform(identity.socialPlatform())
        .profileUrl(request.getProfile() != null ? request.getProfile().getPhotoUrl() : null)
        .role(Role.ROLE_USER)
        .accountStatus(AccountStatus.ACTIVE_ACCOUNT)
        .isFirstLogin(true)
        .isFirstItemPosted(false)
        .isItemCategorySaved(false)
        .isMemberLocationSaved(false)
        .isRequiredTermsAgreed(false)
        .isMarketingInfoAgreed(false)
        .isActivityNotificationAgreed(false)
        .isChatNotificationAgreed(false)
        .isContentNotificationAgreed(false)
        .isTradeNotificationAgreed(false)
        .isDeleted(false)
        .totalLikeCount(0)
        .build();
  }

  private boolean isSuspensionExpired(Member member) {
    return member.getSuspendedUntil() != null && member.getSuspendedUntil().isBefore(LocalDateTime.now());
  }

  /**
   * 정지 기간 만료 자동 해제: 회원 상태 복구 > 진행 중 제재 이력 해제 기록
   */
  private void liftExpiredSuspension(Member member) {
    log.info("정지 기간 만료, 자동 해제: memberId={}", member.getMemberId());
    member.setAccountStatus(AccountStatus.ACTIVE_ACCOUNT);
    member.setSuspendReason(null);
    member.setSuspendedAt(null);
    member.setSuspendedUntil(null);
    memberRepository.save(member);

    sanctionHistoryRepository
        .findLatestActiveSuspension(member.getMemberId())
        .ifPresent(sanctionToAutoLift -> {
          sanctionToAutoLift.setLiftedAt(LocalDateTime.now());
          sanctionToAutoLift.setLiftedReason("자동 해제 (기간 만료)");
          sanctionHistoryRepository.save(sanctionToAutoLift);
          log.debug("제재 이력 자동 해제: sanctionHistoryId={}", sanctionToAutoLift.getSanctionHistoryId());
        });
  }

  /**
   * 강제 탈퇴 차단 응답: 토큰 없이 영구 정지 형태 (앱의 기존 정지 화면 사용)
   */
  private AuthResponse buildForceWithdrawBlockedResponse() {
    return AuthResponse.builder()
        .accessToken(null)
        .refreshToken(null)
        .accountStatus(AccountStatus.SUSPENDED_ACCOUNT)
        .suspendReason(FORCE_WITHDRAW_BLOCK_REASON)
        .suspendedUntil(AccountStatus.PERMANENT_SUSPENSION_UNTIL)
        .build();
  }

  /**
   * 정지 중 로그인 응답: 토큰 없이 정지 사유·기한만 (실패 이력 기록)
   */
  private AuthResponse buildSuspendedLoginResponse(Member member, SocialPlatform socialPlatform) {
    log.info("정지 계정 로그인 시도: memberId={}, suspendedUntil={}", member.getMemberId(), member.getSuspendedUntil());
    loginHistoryService.recordFromCurrentRequest(
        member.getMemberId(), socialPlatform, LoginResult.FAIL,
        "SuspendedAccount: " + member.getSuspendReason());
    return AuthResponse.builder()
        .accessToken(null)
        .refreshToken(null)
        .accountStatus(member.getAccountStatus())
        .suspendReason(member.getSuspendReason())
        .suspendedUntil(member.getSuspendedUntil())
        .build();
  }

  /**
   * 토큰 발급: access·refresh 생성 > refresh Redis 저장(RT:{memberId}) > 성공 이력 기록
   */
  private AuthResponse issueLoginTokens(Member member, SocialPlatform socialPlatform) {
    CustomUserDetails customUserDetails = new CustomUserDetails(member);
    String sessionId = jwtUtil.newSessionId();
    String accessToken = jwtUtil.createAccessToken(customUserDetails, sessionId);
    String refreshToken = jwtUtil.createRefreshToken(customUserDetails, sessionId);
    log.debug("로그인 성공: memberId={}", customUserDetails.getMemberId());

    redisTemplate.opsForValue().set(
        REFRESH_KEY_PREFIX + customUserDetails.getMemberId(),
        refreshToken,
        jwtUtil.getRefreshExpirationTime(),
        TimeUnit.MILLISECONDS
    );

    loginHistoryService.recordFromCurrentRequest(
        member.getMemberId(), socialPlatform, LoginResult.SUCCESS, null);

    return AuthResponse.builder()
        .accessToken(accessToken)
        .refreshToken(refreshToken)
        .accountStatus(member.getAccountStatus())
        .isFirstLogin(member.getIsFirstLogin())
        .isFirstItemPosted(member.getIsFirstItemPosted())
        .isItemCategorySaved(member.getIsItemCategorySaved())
        .isMemberLocationSaved(member.getIsMemberLocationSaved())
        .isMarketingInfoAgreed(member.getIsMarketingInfoAgreed())
        .isRequiredTermsAgreed(member.getIsRequiredTermsAgreed())
        .build();
  }

  /**
   * refreshToken을 통해 accessToken을 재발급합니다
   *
   * @param request refreshToken
   * @return 재발급 된 accessToken
   */
  @Transactional
  public AuthResponse reissue(AuthRequest request) {

    log.debug("accessToken이 만료되어 토큰 재발급을 진행합니다.");

    String refreshToken = request.getRefreshToken();

    if (nvl(refreshToken, "").isBlank()) {
      log.warn("refreshToken을 찾을 수 없습니다.");
      throw new CustomException(ErrorCode.REFRESH_TOKEN_NOT_FOUND);
    }

    // 검증 (서명, 만료, 폐기, refresh 용도)
    CustomUserDetails customUserDetails = authenticateRefreshToken(refreshToken);
    Member member = customUserDetails.getMember();

    if (member.getAccountStatus() == AccountStatus.SUSPENDED_ACCOUNT) {
      log.warn("정지 계정 토큰 재발급 시도: memberId={}", member.getMemberId());
      throw new SuspendedMemberException(member.getSuspendReason(), member.getSuspendedUntil());
    }

    // 재발급 (로그인 세션 유지, sid 없는 옛 토큰은 토큰에서 만든 고정 세션: 재시도도 같은 세션)
    String sessionId = Optional.ofNullable(jwtUtil.getSessionId(refreshToken))
        .orElseGet(() -> UUID.nameUUIDFromBytes(refreshToken.getBytes(StandardCharsets.UTF_8)).toString());
    String newAccessToken = jwtUtil.createAccessToken(customUserDetails, sessionId);
    String newRefreshToken = jwtUtil.createRefreshToken(customUserDetails, sessionId);

    // 세션별 대조 (여러 기기는 세션이 달라 서로 영향 없음)
    if (!refreshTokenSessionStore.rotate(sessionId, refreshToken, newRefreshToken, jwtUtil.getRefreshExpirationTime())) {
      log.warn("[auth reissue] rejected 401 : outdated refresh token, memberId={}", member.getMemberId());
      throw new CustomException(ErrorCode.EXPIRED_REFRESH_TOKEN);
    }

    // 새 RefreshToken을 Redis에 저장 (기존 RT 덮어쓰기로 자동 무효화)
    redisTemplate.opsForValue().set(
        REFRESH_KEY_PREFIX + customUserDetails.getMemberId(),
        newRefreshToken,
        jwtUtil.getRefreshExpirationTime(),
        TimeUnit.MILLISECONDS
    );

    return AuthResponse.builder()
        .accessToken(newAccessToken)
        .refreshToken(newRefreshToken)
        .isFirstLogin(member.getIsFirstLogin())
        .isFirstItemPosted(member.getIsFirstItemPosted())
        .isItemCategorySaved(member.getIsItemCategorySaved())
        .isMemberLocationSaved(member.getIsMemberLocationSaved())
        .isMarketingInfoAgreed(member.getIsMarketingInfoAgreed())
        .isRequiredTermsAgreed(member.getIsRequiredTermsAgreed())
        .build();
  }

  /**
   * refresh 토큰 인증: 서명·만료 > 용도 > 회원·폐기 확인
   * 폐기된 토큰은 만료로 응답 (앱이 로그인 화면으로 전환)
   * 저장값(RT:)과는 비교 안 함: 회원당 1개라 여러 기기 회원이 로그아웃됨 (세션별 대조는 reissue)
   */
  private CustomUserDetails authenticateRefreshToken(String refreshToken) {
    try {
      if (!jwtUtil.validateToken(refreshToken) || !"refresh".equals(jwtUtil.getCategory(refreshToken))) {
        log.warn("[auth reissue] rejected 401 : not a valid refresh token");
        throw new CustomException(ErrorCode.INVALID_REFRESH_TOKEN);
      }
      return (CustomUserDetails) jwtUtil.getAuthentication(refreshToken).getPrincipal();
    } catch (ExpiredJwtException e) { // #81
      log.warn("만료된 refreshToken 입니다: {}", e.getMessage());
      throw new CustomException(ErrorCode.EXPIRED_REFRESH_TOKEN);
    } catch (CustomException rejected) {
      if (rejected.getErrorCode() != ErrorCode.TOKEN_BLACKLISTED) {
        throw rejected;
      }
      log.warn("[auth reissue] rejected 401 : revoked refresh token");
      throw new CustomException(ErrorCode.EXPIRED_REFRESH_TOKEN);
    }
  }

  /**
   * 로그아웃
   * 엑세스 토큰을 블랙리스트에 등록합니다
   * redis에 저장되어있는 리프레시토큰을 삭제합니다
   *
   * @param request accessToken, refreshToken
   */
  @Transactional
  public void logout(AuthRequest request) {

    Member member = request.getMember();
    String accessToken = request.getAccessToken();

    // 세션 폐기 (access·refresh 양쪽, 재발급으로 바뀐 토큰 포함)
    jwtUtil.revokeSession(accessToken);
    if (request.getRefreshToken() != null) {
      jwtUtil.revokeSession(request.getRefreshToken());
      // sid 없는 옛 refresh 토큰: 토큰 자체를 차단
      jwtUtil.blacklistToken(request.getRefreshToken());
    }

    String key = REFRESH_KEY_PREFIX + member.getMemberId();
    jwtUtil.deactivateToken(accessToken, key);
  }
}
