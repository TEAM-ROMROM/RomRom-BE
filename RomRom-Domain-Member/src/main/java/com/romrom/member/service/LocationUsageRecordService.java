package com.romrom.member.service;

import com.romrom.member.entity.mongo.LocationUsageRecord;
import com.romrom.member.entity.mongo.LocationUsageSource;
import com.romrom.member.entity.mongo.LocationUsageType;
import com.romrom.member.repository.mongo.LocationUsageRecordRepository;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 위치정보 확인자료 기록 (#883): 기록 실패가 본 기능을 막지 않음
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class LocationUsageRecordService {

  private final LocationUsageRecordRepository locationUsageRecordRepository;

  // 회원 위치 수집
  public void recordCollection(UUID memberId, LocationUsageSource source) {
    save(memberId, LocationUsageType.COLLECTION, source, null);
  }

  // 다른 회원에게 위치 제공
  public void recordProvision(UUID memberId, UUID recipientMemberId, LocationUsageSource source) {
    save(memberId, LocationUsageType.PROVISION, source, recipientMemberId);
  }

  private void save(UUID memberId, LocationUsageType usageType, LocationUsageSource source, UUID recipientMemberId) {
    LocalDateTime occurredAt = LocalDateTime.now();
    try {
      locationUsageRecordRepository.save(LocationUsageRecord.builder()
          .memberId(memberId)
          .usageType(usageType)
          .source(source)
          .recipientMemberId(recipientMemberId)
          .occurredAt(occurredAt)
          .expireAt(occurredAt.plusMonths(LocationUsageRecord.RETENTION_MONTHS))
          .build());
    } catch (RuntimeException saveException) {
      log.error("[location record] save failed : memberId={}, usageType={}, source={}, error={}",
          memberId, usageType, source, saveException.getMessage());
    }
  }
}
