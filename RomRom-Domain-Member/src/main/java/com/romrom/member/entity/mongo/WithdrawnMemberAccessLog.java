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
 * 탈퇴 회원 접속 기록 분리 보관: 로그인 시각·IP만 (#881)
 * 통신비밀보호법 시행령 제41조②2 로그기록 3개월 > expireAt 도달 시 TTL 자동 삭제
 */
@Document
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WithdrawnMemberAccessLog {

  // 법정 보관 기간 (접속 시점 기준, 개월)
  public static final int RETENTION_MONTHS = 3;

  @Id
  private String withdrawnMemberAccessLogId;

  @Indexed
  private UUID memberId;

  private LocalDateTime loginAt;

  private String ipAddress;

  // 삭제 예정 시각 (loginAt + 3개월)
  @Indexed(name = "expireAt_ttl_idx", expireAfterSeconds = 0)
  private LocalDateTime expireAt;

  public static WithdrawnMemberAccessLog from(LoginHistory loginHistory) {
    return WithdrawnMemberAccessLog.builder()
        .withdrawnMemberAccessLogId(loginHistory.getLoginHistoryId())
        .memberId(loginHistory.getMemberId())
        .loginAt(loginHistory.getLoginAt())
        .ipAddress(loginHistory.getIpAddress())
        .expireAt(loginHistory.getLoginAt().plusMonths(RETENTION_MONTHS))
        .build();
  }
}
