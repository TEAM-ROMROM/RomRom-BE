package com.romrom.application.service;

import com.romrom.member.entity.Member;
import com.romrom.member.repository.MemberRepository;
import com.romrom.report.repository.ChatMessageReportRepository;
import com.romrom.report.repository.ItemReportRepository;
import com.romrom.report.repository.MemberReportRepository;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 탈퇴 회원 대상 신고 기록: 탈퇴 후 1년 보관 > 만료 시 파기 (#881)
 * 대상 3종: 회원 신고, 채팅 메시지 신고, 물품 신고(탈퇴 회원 물품) / 신고자가 탈퇴한 신고는 건드리지 않음
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class WithdrawnMemberReportRetentionService {

  // 탈퇴 후 신고 보관 기간 (년)
  public static final int REPORT_RETENTION_YEARS = 1;

  private final MemberRepository memberRepository;
  private final MemberReportRepository memberReportRepository;
  private final ChatMessageReportRepository chatMessageReportRepository;
  private final ItemReportRepository itemReportRepository;

  /**
   * 보관 만료 회원 조회 > 회원별 신고 삭제 (재실행해도 안전)
   */
  @Transactional
  public int destroyExpiredReports() {
    LocalDateTime threshold = LocalDateTime.now().minusYears(REPORT_RETENTION_YEARS);
    int destroyedReportCount = 0;
    for (Member withdrawnMember : memberRepository.findByWithdrawnAtBefore(threshold)) {
      var memberReports = memberReportRepository.findAllByTargetMember(withdrawnMember);
      var chatMessageReports = chatMessageReportRepository.findAllByTargetMember(withdrawnMember);
      var itemReports = itemReportRepository.findAllByItemMember(withdrawnMember);
      memberReportRepository.deleteAll(memberReports);
      chatMessageReportRepository.deleteAll(chatMessageReports);
      itemReportRepository.deleteAll(itemReports);
      destroyedReportCount += memberReports.size() + chatMessageReports.size() + itemReports.size();
    }
    if (destroyedReportCount > 0) {
      log.info("[withdrawn report retention] destroyed : reportCount={}", destroyedReportCount);
    }
    return destroyedReportCount;
  }
}
