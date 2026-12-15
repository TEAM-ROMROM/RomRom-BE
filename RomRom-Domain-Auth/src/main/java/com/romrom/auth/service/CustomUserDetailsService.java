package com.romrom.auth.service;

import com.romrom.auth.dto.CustomUserDetails;
import com.romrom.common.exception.CustomException;
import com.romrom.common.exception.ErrorCode;
import com.romrom.member.entity.Member;
import com.romrom.member.repository.MemberRepository;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class CustomUserDetailsService implements UserDetailsService {

  private static final Pattern MEMBER_ID_PATTERN =
      Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

  private final MemberRepository memberRepository;

  @Override
  public CustomUserDetails loadUserByUsername(String username) throws UsernameNotFoundException {

    if (username == null || username.isBlank()) {
      throw new CustomException(ErrorCode.MEMBER_NOT_FOUND);
    }

    // 토큰 subject: memberId (옛 토큰은 email)
    Member savedMember = (MEMBER_ID_PATTERN.matcher(username).matches()
        ? memberRepository.findById(UUID.fromString(username))
        : memberRepository.findByEmail(username))
        .orElseThrow(() -> new CustomException(ErrorCode.MEMBER_NOT_FOUND));
    return new CustomUserDetails(savedMember);
  }
}
