package com.romrom.member.entity.mongo;

import java.time.LocalDateTime;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * 위치정보 수집·이용·제공 사실 확인자료 (#883): 누구, 언제, 어떤 경로
 * 좌표·주소는 저장하지 않음, expireAt 도달 시 TTL 자동 삭제
 */
@Document
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LocationUsageRecord {

  // 보존 기간 (개월)
  public static final int RETENTION_MONTHS = 6;

  @Id
  private String locationUsageRecordId;

  @Indexed
  private UUID memberId;

  private LocationUsageType usageType;

  private LocationUsageSource source;

  // 제공받은 회원 (제공일 때만)
  private UUID recipientMemberId;

  private LocalDateTime occurredAt;

  @Indexed(name = "expireAt_ttl_idx", expireAfterSeconds = 0)
  private LocalDateTime expireAt;
}
