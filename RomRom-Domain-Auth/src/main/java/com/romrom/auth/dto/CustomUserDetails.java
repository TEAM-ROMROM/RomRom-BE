package com.romrom.auth.dto;

import com.romrom.common.exception.CustomException;
import com.romrom.common.exception.ErrorCode;
import com.romrom.common.privacy.ViewerPrincipal;
import com.romrom.member.entity.Member;
import java.security.Principal;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

@Getter
@Slf4j
public class CustomUserDetails implements UserDetails, Principal, ViewerPrincipal {

  private final Member member;
  private LocalDateTime expiresAt;
  private Map<String, Object> attributes;

  public CustomUserDetails(Member member) {
    this.member = member;
  }

  public CustomUserDetails(Member member, Map<String, Object> attributes) {
    this.member = member;
    this.attributes = attributes;
  }

  @Override
  public Collection<? extends GrantedAuthority> getAuthorities() {
    return Collections.singletonList(new SimpleGrantedAuthority(member.getRole().name()));
  }

  @Override
  public String getPassword() {
    return ""; // 소셜 로그인 회원은 패스워드 미사용
  }

  @Override
  public String getUsername() {
    // 화면·로그 표시용 (토큰 subject 아님), email 없는 회원은 memberId
    return member.getEmail() != null ? member.getEmail() : getMemberId();
  }

  @Override
  public boolean isAccountNonExpired() {
    return member.getAccountStatus() != null && member.getAccountStatus() != null; // 필요에 따라 로직 보완
  }

  @Override
  public boolean isAccountNonLocked() {
    return member.getAccountStatus() != null && member.getAccountStatus() != null;
  }

  @Override
  public boolean isCredentialsNonExpired() {
    return true;
  }

  @Override
  public boolean isEnabled() {
    return member.getAccountStatus() != null && member.getAccountStatus() != null;
  }

  public String getMemberId() {
    return member.getMemberId().toString();
  }

  public void confirmExpire(long remainingMillis) {
    this.expiresAt = LocalDateTime.now().plus(remainingMillis, ChronoUnit.MILLIS);
  }

  @Override
  public String getName() {
    // STOMP 사용자 목적지 키 (email 없는 회원 포함)
    return getMemberId();
  }

  public void validateExpiration() {
    if (this.getExpiresAt() == null || this.getExpiresAt().isBefore(LocalDateTime.now())) {
      log.error("사용자: {} 토큰 만료", this.getMemberId());
      throw new CustomException(ErrorCode.EXPIRED_ACCESS_TOKEN);
    }
  }
}
