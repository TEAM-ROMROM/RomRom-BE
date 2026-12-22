package com.romrom.ai.repository.mongo;

import com.romrom.ai.entity.mongo.AiUsageHistory;
import com.romrom.common.constant.AiUsageType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.data.mongodb.repository.Aggregation;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface AiUsageHistoryRepository extends MongoRepository<AiUsageHistory, String> {

  Page<AiUsageHistory> findByMemberIdOrderByRequestedAtDesc(UUID memberId, Pageable pageable);

  Page<AiUsageHistory> findByMemberIdAndAiUsageTypeOrderByRequestedAtDesc(UUID memberId, AiUsageType aiUsageType, Pageable pageable);

  Page<AiUsageHistory> findByRelatedEntityIdOrderByRequestedAtDesc(UUID relatedEntityId, Pageable pageable);

  long countByMemberId(UUID memberId);

  long countByMemberIdAndAiUsageType(UUID memberId, AiUsageType aiUsageType);

  void deleteAllByMemberId(UUID memberId);

  // 관제소 AI 현황 (#906)
  long countByRequestedAtGreaterThanEqual(LocalDateTime since);

  long countByRequestedAtGreaterThanEqualAndIsSuccess(LocalDateTime since, Boolean isSuccess);

  List<AiUsageHistory> findTop5ByOrderByRequestedAtDesc();

  // 기간 추정 비용 합 (기록이 없으면 빈 목록)
  @Aggregation(pipeline = {
      "{ '$match': { 'requestedAt': { '$gte': ?0 } } }",
      "{ '$group': { '_id': null, 'totalUsd': { '$sum': '$estimatedCostUsd' } } }",
      "{ '$project': { '_id': 0, 'totalUsd': 1 } }"
  })
  List<Double> sumEstimatedCostUsdSince(LocalDateTime since);
}
