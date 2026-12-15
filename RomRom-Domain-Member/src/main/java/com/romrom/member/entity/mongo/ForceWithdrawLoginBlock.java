package com.romrom.member.entity.mongo;

import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * 강제 탈퇴 회원 재가입 차단용 식별값: 원문 없이 HMAC 해시만 보관 (자발적 탈퇴는 기록하지 않음)
 * expireAt 도달 시 TTL 자동 삭제
 */
@Document
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ForceWithdrawLoginBlock {

  // 차단 보관 기간 (강제 탈퇴 시점 기준, 년)
  public static final int RETENTION_YEARS = 1;

  // 식별값의 HMAC-SHA256 해시 (16진수), 같은 값 재등록은 덮어씀
  @Id
  private String identifierHash;

  private LocalDateTime blockedAt;

  // 삭제 예정 시각 (blockedAt + 1년)
  @Indexed(name = "expireAt_ttl_idx", expireAfterSeconds = 0)
  private LocalDateTime expireAt;
}
