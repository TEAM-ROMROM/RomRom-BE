package com.romrom.member.service;

import com.romrom.common.storage.ImageReferenceSource;
import com.romrom.member.entity.Member;
import com.romrom.member.repository.MemberRepository;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 이미지 참조: 회원 프로필 사진
 */
@Component
@RequiredArgsConstructor
public class MemberImageReferenceSource implements ImageReferenceSource {

  private final MemberRepository memberRepository;

  @Override
  public Set<UUID> findOwnerIds(String fileName) {
    return memberRepository.findByProfileUrlEndingWith("/" + fileName).stream()
        .map(Member::getMemberId)
        .collect(Collectors.toSet());
  }
}
