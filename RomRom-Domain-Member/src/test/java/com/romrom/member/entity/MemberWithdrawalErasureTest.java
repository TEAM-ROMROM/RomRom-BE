package com.romrom.member.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.romrom.common.constant.Role;
import com.romrom.common.constant.SocialPlatform;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 탈퇴 회원 행 비식별: 거래 상대 화면용 닉네임·회원 ID만 유지 (#881)
 */
class MemberWithdrawalErasureTest {

  @Test
  @DisplayName("비식별 > 닉네임·회원 ID 유지, 식별 정보와 동의 값 삭제")
  void keepsOnlyNicknameAndMemberId() {
    UUID memberId = UUID.randomUUID();
    Member member = Member.builder()
        .memberId(memberId)
        .nickname("사과123")
        .email("user@example.com")
        .firebaseUid("kakao:123")
        .socialPlatform(SocialPlatform.KAKAO)
        .profileUrl("https://example.com/profile.jpg")
        .role(Role.ROLE_USER)
        .password("encoded")
        .lastActiveAt(LocalDateTime.now())
        .searchRadiusInMeters(5000.0)
        .suspendReason("사유")
        .suspendedAt(LocalDateTime.now())
        .suspendedUntil(LocalDateTime.now())
        .isMarketingInfoAgreed(true)
        .marketingConsentChangedAt(LocalDateTime.now())
        .marketingConsentRemindedAt(LocalDateTime.now())
        .isChatNotificationAgreed(true)
        .totalLikeCount(3)
        .build();

    member.eraseWithdrawnPersonalData();

    assertEquals(memberId, member.getMemberId());
    assertEquals("사과123", member.getNickname());
    assertNull(member.getEmail());
    assertNull(member.getFirebaseUid());
    assertNull(member.getSocialPlatform());
    assertNull(member.getProfileUrl());
    assertNull(member.getPassword());
    assertNull(member.getLastActiveAt());
    assertNull(member.getSearchRadiusInMeters());
    assertNull(member.getSuspendReason());
    assertNull(member.getSuspendedAt());
    assertNull(member.getSuspendedUntil());
    assertNull(member.getMarketingConsentChangedAt());
    assertNull(member.getMarketingConsentRemindedAt());
    assertFalse(member.getIsMarketingInfoAgreed());
    assertFalse(member.getIsChatNotificationAgreed());
    assertEquals(0, member.getTotalLikeCount());
  }
}
