package com.romrom.member.service;

import com.romrom.ai.event.EmbeddingRefreshRequestedEvent;
import com.romrom.common.constant.AccountStatus;
import com.romrom.common.constant.OriginalType;
import com.romrom.common.constant.SystemConfigKeys;
import com.romrom.common.service.SystemConfigCacheService;
import com.romrom.common.service.UgcFilterService;
import com.romrom.common.constant.ItemCategory;
import com.romrom.common.exception.CustomException;
import com.romrom.common.exception.ErrorCode;
import com.romrom.member.dto.MemberRequest;
import com.romrom.member.dto.MemberResponse;
import com.romrom.member.entity.Member;
import com.romrom.member.entity.MemberItemCategory;
import com.romrom.member.entity.MemberLocation;
import com.romrom.member.repository.MemberBlockRepository;
import com.romrom.member.repository.MemberItemCategoryRepository;
import com.romrom.member.repository.MemberKeywordAlertRepository;
import com.romrom.member.repository.MemberLocationRepository;
import com.romrom.member.repository.MemberRepository;
import com.romrom.member.util.NicknameRule;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
@Slf4j
public class MemberService {

  private final MemberRepository memberRepository;
  private final MemberLocationRepository memberLocationRepository;
  private final MemberItemCategoryRepository memberItemCategoryRepository;
  private final MemberBlockRepository memberBlockRepository;
  private final MemberKeywordAlertRepository memberKeywordAlertRepository;
  private final ApplicationEventPublisher eventPublisher;
  private final UgcFilterService ugcFilterService;
  private final SystemConfigCacheService systemConfigCacheService;

  /**
   * 정지 여부 조회 (열려 있는 채팅 연결의 전송 차단용)
   */
  @Transactional(readOnly = true)
  public boolean isSuspendedMember(UUID memberId) {
    return memberRepository.existsByMemberIdAndAccountStatus(memberId, AccountStatus.SUSPENDED_ACCOUNT);
  }

  /**
   * 사용자 정보 반환
   */
  @Transactional(readOnly = true)
  public MemberResponse getMemberInfo(Member member) {
    MemberLocation memberLocation = memberLocationRepository.findByMemberMemberId(member.getMemberId())
      .orElse(null);

    if (memberLocation != null) {
      member.setLocationAddress(memberLocation.getFullAddress());
    }

    List<MemberItemCategory> memberItemCategory = memberItemCategoryRepository.findByMemberMemberId(member.getMemberId());

    return MemberResponse.builder()
      .member(member)
      .memberLocation(memberLocation)
      .memberItemCategories(memberItemCategory)
      .build();
  }

  /**
   * memberId로 회원 정보 반환 (타인 프로필 조회)
   */
  @Transactional(readOnly = true)
  public MemberResponse getMemberInfoById(MemberRequest request) {
    UUID currentMemberId = request.getMember().getMemberId();
    UUID memberId = request.getMemberId();
    Member member = memberRepository.findById(memberId)
      .orElseThrow(() -> new CustomException(ErrorCode.MEMBER_NOT_FOUND));
    member.setOnlineIfActiveWithin90Seconds();
    MemberLocation memberLocation = memberLocationRepository.findByMemberMemberId(memberId)
      .orElseGet(() -> {
        log.warn("회원 위치 정보 없음: memberId={}", memberId);
        return null;
      });

    // 위치 주소 세팅
    if (memberLocation != null) {
      member.setLocationAddress(memberLocation.getFullAddress());
    }

    // isBlocked 세팅 (내가 해당 회원을 차단했는지)
    boolean isBlocked = memberBlockRepository.existsByBlockerAndBlocked(currentMemberId, memberId);
    member.setIsBlocked(isBlocked);

    List<MemberItemCategory> memberItemCategory = memberItemCategoryRepository.findByMemberMemberId(memberId);

    return MemberResponse.builder()
      .member(member)
      .memberLocation(memberLocation)
      .memberItemCategories(memberItemCategory)
      .build();
  }

  /**
   * 회원 선호 카테고리 리스트 저장
   */
  @Transactional
  public void saveMemberItemCategories(MemberRequest request) {
    // 회원 정보 추출
    Member member = request.getMember();

    // 기존 선호 카테고리 삭제
    memberItemCategoryRepository.deleteByMemberMemberId(member.getMemberId());

    // 새로운 선호 카테고리 생성 및 저장
    List<MemberItemCategory> preferences = new ArrayList<>();
    for (int code : request.getPreferredCategories()) {
      ItemCategory itemCategory = ItemCategory.fromCode(code);
      MemberItemCategory preference = MemberItemCategory.builder()
        .member(member)
        .itemCategory(itemCategory)
        .build();
      preferences.add(preference);
    }

    List<MemberItemCategory> memberItemCategories = memberItemCategoryRepository.saveAll(preferences);

    // 회원 선호 카테고리 저장 완료
    member.setIsItemCategorySaved(true);
    memberRepository.save(member);

    // 회원 선호 카테고리 임베딩 생성 (커밋 후 비동기)
    String categoryText = memberItemCategories.stream()
        .map(mic -> mic.getItemCategory().name())
        .collect(Collectors.joining(", "));
    eventPublisher.publishEvent(new EmbeddingRefreshRequestedEvent(
        member.getMemberId(), OriginalType.CATEGORY, categoryText));

    log.info("회원 선호 카테고리 저장 완료: memberId={}, 카테고리 수={}", member.getMemberId(), memberItemCategories.size());
  }

  /**
   * 회원 관련 데이터 삭제 (Member 도메인 내 데이터만)
   * Application Service에서 호출되는 순수 도메인 로직
   */
  @Transactional
  public void deleteMemberRelatedData(MemberRequest request) {
    Member member = request.getMember();

    // 회원 위치정보 삭제 (hardDelete)
    memberLocationRepository.deleteByMemberMemberId(member.getMemberId());

    // 회원 선호 카테고리 삭제 (hardDelete)  
    memberItemCategoryRepository.deleteByMemberMemberId(member.getMemberId());

    // 키워드 알림 삭제 (hardDelete, #873)
    memberKeywordAlertRepository.deleteAllByMemberMemberId(member.getMemberId());

    // 회원 탈퇴 상태 설정
    member.setAccountStatus(AccountStatus.DELETE_ACCOUNT);

    // 회원 이메일, 닉네임 초기화
    member.setEmail(null);
    //member.setNickname(null); // 채팅방 조회시 탈퇴한 회원도 닉네임이 필요하므로 주석처리
    memberRepository.save(member);
  }

  /**
   * 이용약관 동의
   * 마케팅 정보 수신 동의 여부 및 필수 이용약관 동의 여부를 저장합니다
   *
   * @param request accessToken, refreshToken, isMarketingInfoAgreed
   */
  @Transactional
  public MemberResponse saveTermsAgreement(MemberRequest request) {
    Member member = request.getMember();
    member.setIsRequiredTermsAgreed(true);
    member.changeMarketingConsent(Boolean.TRUE.equals(request.getIsMarketingInfoAgreed()), LocalDateTime.now());
    // 마케팅 동의 여부와 무관하게 앱 알림은 기본적으로 활성화
    member.setIsActivityNotificationAgreed(true);
    member.setIsChatNotificationAgreed(true);
    member.setIsContentNotificationAgreed(true);
    member.setIsTradeNotificationAgreed(true);
    Member savedMember = memberRepository.save(member);

    return MemberResponse.builder()
      .member(savedMember)
      .build();
  }

  /**
   * 알림 수신 동의 여부 업데이트
   */
  @Transactional
  public MemberResponse updateNotificationAgreed(MemberRequest request) {
    Member member = request.getMember();
    member.changeMarketingConsent(request.getIsMarketingInfoAgreed(), LocalDateTime.now());
    applyIfNotNull(request.getIsActivityNotificationAgreed(), member.getIsActivityNotificationAgreed(), member::setIsActivityNotificationAgreed);
    applyIfNotNull(request.getIsChatNotificationAgreed(), member.getIsChatNotificationAgreed(), member::setIsChatNotificationAgreed);
    applyIfNotNull(request.getIsContentNotificationAgreed(), member.getIsContentNotificationAgreed(), member::setIsContentNotificationAgreed);
    applyIfNotNull(request.getIsTradeNotificationAgreed(), member.getIsTradeNotificationAgreed(), member::setIsTradeNotificationAgreed);
    applyDoNotDisturbSetting(request, member);
    return MemberResponse.builder()
        .member(memberRepository.save(member))
        .build();
  }

  /**
   * 탐색 범위 설정
   */
  @Transactional
  public void setSearchRadius(MemberRequest request) {
    Member member = request.getMember();
    member.setSearchRadiusInMeters(request.getSearchRadiusInMeters());
    memberRepository.save(member);
  }

  /**
   * 회원 프로필 변경
   * 닉네임 및 프로필 사진 변경
   */
  @Transactional
  public void updateMemberProfile(MemberRequest request) {

    Member member = request.getMember();
    boolean isNicknameRuleEnforced = isNicknameRuleEnforced();
    // 규칙 스위치 ON > 앞뒤 공백 제거 후 비교·검사 (OFF > 기존 동작 그대로)
    String newNickname = isNicknameRuleEnforced && request.getNickname() != null
        ? request.getNickname().trim()
        : request.getNickname();

    // 닉네임 변경
    if (StringUtils.hasText(newNickname) &&
        !newNickname.equals(member.getNickname())) {

      // 닉네임 규칙 (길이·허용 문자·예약어, 스위치 ON일 때만)
      if (isNicknameRuleEnforced) {
        validateNicknameRule(newNickname);
      }

      // UGC 필터링 (중복 검사 전에 먼저 수행)
      ugcFilterService.validate(newNickname, "nickname");

      // 중복 검사
      if (memberRepository.existsByNicknameAndMemberIdNot(newNickname, member.getMemberId())) {
        log.warn("닉네임 중복: {}", newNickname);
        throw new CustomException(ErrorCode.DUPLICATE_NICKNAME);
      }

      member.setNickname(newNickname);
    }

    // 프로필 URL 변경
    if (StringUtils.hasText(request.getProfileUrl())) {
      member.setProfileUrl(request.getProfileUrl());
    }

    memberRepository.save(member);
  }

  /**
   * 닉네임 규칙 검사 (위반 > 사유별 에러 코드)
   */
  private void validateNicknameRule(String nickname) {
    NicknameRule.findViolation(nickname).ifPresent(violation -> {
      log.warn("[member nickname] rejected 400 : {}", violation.name());
      throw new CustomException(violation);
    });
  }

  /**
   * system_config 닉네임 규칙 스위치 (없음·그 외 값 > false)
   */
  private boolean isNicknameRuleEnforced() {
    return Boolean.parseBoolean(
        systemConfigCacheService.getOrDefault(SystemConfigKeys.MEMBER_NICKNAME_RULE_ENFORCED, "false"));
  }

  /**
   * 활성 회원 수 조회 (관리자용)
   */
  @Transactional(readOnly = true)
  public long countActiveMembers() {
    return memberRepository.countActiveMembers();
  }

  /**
   * PK 기반 회원조회
   */
  @Transactional(readOnly = true)
  public Member findMemberById(UUID memberId) {
    return memberRepository.findById(memberId)
      .orElseThrow(() -> {
        log.warn("PK: {}에 해당하는 회원을 찾을 수 없습니다.", memberId);
        return new CustomException(ErrorCode.MEMBER_NOT_FOUND);
      });
  }

  // 방해금지 설정 반영 (보낸 항목만, #861)
  private void applyDoNotDisturbSetting(MemberRequest request, Member member) {
    applyIfNotNull(request.getIsDoNotDisturbEnabled(), member.getIsDoNotDisturbEnabled(), member::setIsDoNotDisturbEnabled);
    if (request.getDoNotDisturbStartTime() != null) {
      member.setDoNotDisturbStartTime(request.getDoNotDisturbStartTime());
    }
    if (request.getDoNotDisturbEndTime() != null) {
      member.setDoNotDisturbEndTime(request.getDoNotDisturbEndTime());
    }
  }

  /**
   * newValue가 null 이면 유지
   * newValue가 현재랑 동일하면 no-op
   */
  private void applyIfNotNull(Boolean newValue, Boolean currentValue, Consumer<Boolean> setter) {
    if (newValue == null) {
      return;
    }
    if (newValue.equals(currentValue)) {
      return;
    }
    setter.accept(newValue);
  }
}