package com.romrom.member.repository;

import com.romrom.member.entity.MemberWithdrawalCleanupTask;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface MemberWithdrawalCleanupTaskRepository extends JpaRepository<MemberWithdrawalCleanupTask, UUID> {

  /**
   * 실행 선점: 실행 가능한 작업만 임대 만료 시각으로 밀기 (동시 실행 방지, 1 > 선점 성공)
   */
  @Transactional
  @Modifying(clearAutomatically = true)
  @Query("UPDATE MemberWithdrawalCleanupTask t SET t.nextAttemptAt = :leaseUntil "
      + "WHERE t.memberWithdrawalCleanupTaskId = :taskId AND t.nextAttemptAt <= :now")
  int claim(@Param("taskId") UUID taskId, @Param("now") LocalDateTime now, @Param("leaseUntil") LocalDateTime leaseUntil);

  List<MemberWithdrawalCleanupTask> findByNextAttemptAtLessThanEqual(LocalDateTime now);

  List<MemberWithdrawalCleanupTask> findByCreatedDateBefore(LocalDateTime threshold);
}
