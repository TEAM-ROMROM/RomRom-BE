package com.romrom.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.romrom.member.entity.Member;
import com.romrom.member.repository.MemberRepository;
import com.romrom.report.entity.ChatMessageReport;
import com.romrom.report.entity.ItemReport;
import com.romrom.report.entity.MemberReport;
import com.romrom.report.repository.ChatMessageReportRepository;
import com.romrom.report.repository.ItemReportRepository;
import com.romrom.report.repository.MemberReportRepository;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class WithdrawnMemberReportRetentionServiceTest {

  private final MemberRepository memberRepository = mock(MemberRepository.class);
  private final MemberReportRepository memberReportRepository = mock(MemberReportRepository.class);
  private final ChatMessageReportRepository chatMessageReportRepository = mock(ChatMessageReportRepository.class);
  private final ItemReportRepository itemReportRepository = mock(ItemReportRepository.class);
  private final WithdrawnMemberReportRetentionService service = new WithdrawnMemberReportRetentionService(
      memberRepository, memberReportRepository, chatMessageReportRepository, itemReportRepository);

  @Test
  void asksOnlyForMembersWithdrawnMoreThanOneYearAgo() {
    when(memberRepository.findByWithdrawnAtBefore(any())).thenReturn(List.of());
    LocalDateTime before = LocalDateTime.now();

    service.destroyExpiredReports();

    ArgumentCaptor<LocalDateTime> threshold = ArgumentCaptor.forClass(LocalDateTime.class);
    verify(memberRepository).findByWithdrawnAtBefore(threshold.capture());
    assertThat(threshold.getValue()).isBetween(before.minusYears(1).minusSeconds(5), LocalDateTime.now().minusYears(1));
  }

  @Test
  void destroysAllThreeReportKindsOfExpiredMembers() {
    Member expiredMember = new Member();
    var memberReports = List.of(new MemberReport());
    var chatReports = List.of(new ChatMessageReport(), new ChatMessageReport());
    var itemReports = List.of(new ItemReport());
    when(memberRepository.findByWithdrawnAtBefore(any())).thenReturn(List.of(expiredMember));
    when(memberReportRepository.findAllByTargetMember(expiredMember)).thenReturn(memberReports);
    when(chatMessageReportRepository.findAllByTargetMember(expiredMember)).thenReturn(chatReports);
    when(itemReportRepository.findAllByItemMember(expiredMember)).thenReturn(itemReports);

    int destroyedCount = service.destroyExpiredReports();

    assertThat(destroyedCount).isEqualTo(4);
    verify(memberReportRepository).deleteAll(memberReports);
    verify(chatMessageReportRepository).deleteAll(chatReports);
    verify(itemReportRepository).deleteAll(itemReports);
  }

  @Test
  void touchesNothingWhenNoMemberIsExpired() {
    when(memberRepository.findByWithdrawnAtBefore(any())).thenReturn(List.of());

    assertThat(service.destroyExpiredReports()).isZero();

    verify(memberReportRepository, never()).deleteAll(any(Iterable.class));
  }
}
