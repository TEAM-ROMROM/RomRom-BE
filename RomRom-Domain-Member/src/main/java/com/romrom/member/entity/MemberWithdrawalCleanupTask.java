package com.romrom.member.entity;

import com.romrom.common.constant.WithdrawalCleanupStep;
import com.romrom.common.entity.postgres.BasePostgresEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 탈퇴 외부 정리 작업: 남은 단계와 그 단계에 필요한 식별자만 보관, 전부 끝나면 행 삭제 (#881)
 * 정리가 끝날 때까지 재시도, 5일 넘게 남으면 삭제하지 않고 오류 로그로 알림 (표준 개인정보 보호지침 제10조①)
 * 테이블 원본: Flyway V1_4_79
 */
@Entity
@Table(name = "member_withdrawal_cleanup_task")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MemberWithdrawalCleanupTask extends BasePostgresEntity {

  // 식별자를 담은 작업 행의 최대 보관 일수
  public static final int MAXIMUM_RETENTION_DAYS = 5;

  private static final String LINE_DELIMITER = "\n";

  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  @Column(updatable = false, nullable = false)
  private UUID memberWithdrawalCleanupTaskId;

  @Column(nullable = false, updatable = false)
  private UUID memberId;

  // Firebase 계정 확인용, 해당 단계 완료 시 삭제
  private String email;
  private String firebaseUid;

  // 삭제할 파일 주소 (줄바꿈 구분), 삭제된 주소는 제거
  @Column(columnDefinition = "TEXT")
  private String fileUrls;

  // 남은 단계 (줄바꿈 구분)
  @Column(nullable = false, columnDefinition = "TEXT")
  private String pendingSteps;

  @Column(nullable = false)
  private int attemptCount;

  // 다음 실행 가능 시각 (실행 중에는 임대 만료 시각)
  @Column(nullable = false)
  private LocalDateTime nextAttemptAt;

  public static MemberWithdrawalCleanupTask create(UUID memberId, String email, String firebaseUid,
      Collection<String> fileUrls, Set<WithdrawalCleanupStep> steps, LocalDateTime now) {
    MemberWithdrawalCleanupTask task = new MemberWithdrawalCleanupTask();
    task.memberId = memberId;
    task.email = email;
    task.firebaseUid = firebaseUid;
    task.replaceFileUrls(fileUrls);
    task.replacePendingSteps(steps);
    task.nextAttemptAt = now;
    return task;
  }

  public List<String> getFileUrlList() {
    return fileUrls == null ? new ArrayList<>() : new ArrayList<>(Arrays.asList(fileUrls.split(LINE_DELIMITER)));
  }

  public void replaceFileUrls(Collection<String> remainingFileUrls) {
    this.fileUrls = remainingFileUrls.isEmpty() ? null
        : remainingFileUrls.stream().distinct().collect(Collectors.joining(LINE_DELIMITER));
  }

  public void addFileUrls(Collection<String> additionalFileUrls) {
    List<String> mergedFileUrls = getFileUrlList();
    mergedFileUrls.addAll(additionalFileUrls);
    replaceFileUrls(mergedFileUrls);
  }

  public Set<WithdrawalCleanupStep> getPendingStepSet() {
    Set<WithdrawalCleanupStep> steps = EnumSet.noneOf(WithdrawalCleanupStep.class);
    if (pendingSteps != null && !pendingSteps.isEmpty()) {
      Arrays.stream(pendingSteps.split(LINE_DELIMITER)).map(WithdrawalCleanupStep::valueOf).forEach(steps::add);
    }
    return steps;
  }

  /**
   * 단계 완료 > 남은 단계에서 제거, 더 필요 없는 식별자 삭제
   */
  public void completeStep(WithdrawalCleanupStep step) {
    Set<WithdrawalCleanupStep> steps = getPendingStepSet();
    steps.remove(step);
    replacePendingSteps(steps);
    if (step == WithdrawalCleanupStep.FIREBASE_ACCOUNT) {
      this.email = null;
      this.firebaseUid = null;
    }
  }

  public boolean isFinished() {
    return getPendingStepSet().isEmpty();
  }

  /**
   * 실패 후 재시도 예약: 5분부터 2배씩, 최대 6시간
   */
  public void scheduleRetry(LocalDateTime now) {
    this.attemptCount++;
    long delayMinutes = Math.min(5L << Math.min(attemptCount - 1, 10), 360L);
    this.nextAttemptAt = now.plusMinutes(delayMinutes);
  }

  private void replacePendingSteps(Set<WithdrawalCleanupStep> steps) {
    this.pendingSteps = steps.stream().map(Enum::name).collect(Collectors.joining(LINE_DELIMITER));
  }
}
