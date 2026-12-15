package com.romrom.member.service;

import com.romrom.member.entity.mongo.ForceWithdrawLoginBlock;
import com.romrom.member.repository.mongo.ForceWithdrawLoginBlockRepository;
import java.time.LocalDateTime;
import java.util.Collection;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 강제 탈퇴 차단 식별값 저장소: 해시 저장(1년), 유효 여부 조회
 */
@Service
@RequiredArgsConstructor
public class ForceWithdrawLoginBlockStore {

  private final ForceWithdrawLoginBlockRepository blockRepository;

  public void saveAll(Collection<String> identifierHashes, LocalDateTime blockedAt) {
    for (String identifierHash : identifierHashes) {
      blockRepository.save(ForceWithdrawLoginBlock.builder()
          .identifierHash(identifierHash)
          .blockedAt(blockedAt)
          .expireAt(blockedAt.plusYears(ForceWithdrawLoginBlock.RETENTION_YEARS))
          .build());
    }
  }

  // 만료된 기록은 TTL 삭제 전이라도 무시
  public boolean hasActiveBlock(String identifierHash, LocalDateTime now) {
    return blockRepository.findById(identifierHash)
        .filter(block -> block.getExpireAt().isAfter(now))
        .isPresent();
  }
}
