package com.romrom.common.repository;

import com.romrom.common.entity.postgres.AdminAuditLog;
import java.util.UUID;
import java.time.LocalDateTime;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * 관리자 작업 기록 저장소 (#874): 목록은 Specification 조건 1회 조회 (연관 없음 > N+1 없음)
 */
public interface AdminAuditLogRepository extends JpaRepository<AdminAuditLog, UUID>,
    JpaSpecificationExecutor<AdminAuditLog> {

  long countByCreatedDateBefore(LocalDateTime threshold);

  // 보관 기간 지난 관리자 접속 기록 일괄 삭제
  @Transactional
  @Modifying
  @Query("delete from AdminAuditLog a where a.createdDate < :threshold")
  int deleteCreatedBefore(@Param("threshold") LocalDateTime threshold);
}
