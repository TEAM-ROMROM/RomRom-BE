package com.romrom.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.romrom.application.event.WithdrawalCleanupRequestedEvent;
import com.romrom.common.constant.WithdrawalCleanupStep;
import com.romrom.common.constant.OriginalType;
import com.romrom.common.repository.EmbeddingRepository;
import com.romrom.item.entity.postgres.Item;
import com.romrom.item.entity.postgres.ItemImage;
import com.romrom.item.repository.postgres.ItemPromotionHistoryRepository;
import com.romrom.item.repository.postgres.ItemRepository;
import com.romrom.item.repository.postgres.TradeRequestHistoryRepository;
import com.romrom.item.repository.postgres.TradeReviewRepository;
import com.romrom.item.repository.postgres.UserInteractionScoreRepository;
import com.romrom.item.repository.postgres.ViewHistoryRepository;
import com.romrom.member.entity.Member;
import com.romrom.member.entity.MemberWithdrawalCleanupTask;
import com.romrom.member.repository.MemberBlockRepository;
import com.romrom.member.repository.MemberWithdrawalCleanupTaskRepository;
import com.romrom.notification.repository.FcmTokenRepository;
import com.romrom.notification.repository.NotificationHistoryRepository;
import com.romrom.notification.repository.PushCampaignOpenRepository;
import com.romrom.report.repository.ChatMessageReportRepository;
import com.romrom.report.repository.ItemReportRepository;
import com.romrom.report.repository.MemberReportRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

/**
 * 탈퇴 회원 PostgreSQL 기록 파기·비식별과 외부 저장소 정리 이벤트 (#881)
 */
@ExtendWith(MockitoExtension.class)
@org.mockito.junit.jupiter.MockitoSettings(strictness = org.mockito.quality.Strictness.LENIENT)
class WithdrawnMemberRecordPurgeServiceTest {

  @Mock private ItemRepository itemRepository;
  @Mock private TradeRequestHistoryRepository tradeRequestHistoryRepository;
  @Mock private TradeReviewRepository tradeReviewRepository;
  @Mock private ViewHistoryRepository viewHistoryRepository;
  @Mock private UserInteractionScoreRepository userInteractionScoreRepository;
  @Mock private ItemPromotionHistoryRepository itemPromotionHistoryRepository;
  @Mock private EmbeddingRepository embeddingRepository;
  @Mock private MemberBlockRepository memberBlockRepository;
  @Mock private FcmTokenRepository fcmTokenRepository;
  @Mock private NotificationHistoryRepository notificationHistoryRepository;
  @Mock private PushCampaignOpenRepository pushCampaignOpenRepository;
  @Mock private MemberReportRepository memberReportRepository;
  @Mock private ItemReportRepository itemReportRepository;
  @Mock private ChatMessageReportRepository chatMessageReportRepository;
  @Mock private MemberWithdrawalCleanupTaskRepository cleanupTaskRepository;
  @Mock private ApplicationEventPublisher eventPublisher;
  @InjectMocks private WithdrawnMemberRecordPurgeService withdrawnMemberRecordPurgeService;

  private final UUID memberId = UUID.randomUUID();

  @org.junit.jupiter.api.BeforeEach
  void stubCleanupTaskSave() {
    when(cleanupTaskRepository.save(org.mockito.ArgumentMatchers.any()))
        .thenAnswer(invocation -> invocation.getArgument(0));
  }

  @Test
  @DisplayName("물품 > 설명·위치·행정구역·사진 삭제, 물품명 유지")
  void erasesItemContentButKeepsName() {
    Item item = Item.builder()
        .itemName("자전거")
        .itemDescription("연락처 010-0000-0000")
        .tradeSiDo("서울특별시")
        .tradeSiGunGu("광진구")
        .tradeEupMyoenDong("화양동")
        .itemImages(new ArrayList<>(List.of(ItemImage.builder().imageUrl("https://files/item.jpg").build())))
        .build();
    when(itemRepository.findByMemberMemberId(memberId)).thenReturn(List.of(item));

    withdrawnMemberRecordPurgeService.purge(buildMember());

    assertEquals("자전거", item.getItemName());
    assertNull(item.getItemDescription());
    assertNull(item.getLocation());
    assertNull(item.getTradeSiDo());
    assertTrue(item.getItemImages().isEmpty());
  }

  @Test
  @DisplayName("정리 작업 > 비식별 전 이메일·firebaseUid와 파일 주소를 전 단계와 함께 같은 트랜잭션에 저장")
  void storesCleanupTaskWithIdentifiersCapturedBeforeErasure() {
    Item item = Item.builder()
        .itemName("자전거")
        .itemImages(new ArrayList<>(List.of(ItemImage.builder().imageUrl("https://files/item.jpg").build())))
        .build();
    when(itemRepository.findByMemberMemberId(memberId)).thenReturn(List.of(item));
    UUID taskId = UUID.randomUUID();
    when(cleanupTaskRepository.save(org.mockito.ArgumentMatchers.any())).thenAnswer(invocation -> {
      MemberWithdrawalCleanupTask savedTask = invocation.getArgument(0);
      org.springframework.test.util.ReflectionTestUtils.setField(savedTask, "memberWithdrawalCleanupTaskId", taskId);
      return savedTask;
    });
    Member member = buildMember();

    withdrawnMemberRecordPurgeService.purge(member);

    ArgumentCaptor<MemberWithdrawalCleanupTask> taskCaptor = ArgumentCaptor.forClass(MemberWithdrawalCleanupTask.class);
    verify(cleanupTaskRepository).save(taskCaptor.capture());
    MemberWithdrawalCleanupTask task = taskCaptor.getValue();
    assertEquals(memberId, task.getMemberId());
    assertEquals("user@example.com", task.getEmail());
    assertEquals("kakao:123", task.getFirebaseUid());
    assertEquals(List.of("https://files/profile.jpg", "https://files/item.jpg"), task.getFileUrlList());
    assertEquals(java.util.EnumSet.allOf(WithdrawalCleanupStep.class), task.getPendingStepSet());
    verify(eventPublisher).publishEvent(new WithdrawalCleanupRequestedEvent(taskId));
    assertNull(member.getEmail());
  }

  @Test
  @DisplayName("부가 기록 삭제와 자유 입력 비우기, 대상 신고는 유지 (보관 여부 결정 전)")
  void deletesSideRecords() {
    Member member = buildMember();

    withdrawnMemberRecordPurgeService.purge(member);

    verify(notificationHistoryRepository).deleteAllByMember(member);
    verify(fcmTokenRepository).deleteAll(List.of());
    verify(memberBlockRepository).deleteAll(List.of());
    verify(pushCampaignOpenRepository).deleteAllByMemberId(memberId);
    verify(viewHistoryRepository).deleteAllByMemberMemberId(memberId);
    verify(userInteractionScoreRepository).deleteAll(List.of());
    verify(itemPromotionHistoryRepository).deleteAllByMemberMemberId(memberId);
    verify(embeddingRepository).deleteByOriginalIdAndOriginalType(memberId, OriginalType.CATEGORY);
    verify(tradeRequestHistoryRepository).eraseRequestMessagesBySenderId(memberId);
    verify(tradeReviewRepository).eraseReviewCommentsByReviewerId(memberId);
    org.mockito.Mockito.verifyNoInteractions(memberReportRepository, itemReportRepository, chatMessageReportRepository);
  }

  private Member buildMember() {
    return Member.builder()
        .memberId(memberId)
        .email("user@example.com")
        .firebaseUid("kakao:123")
        .profileUrl("https://files/profile.jpg")
        .nickname("사과123")
        .build();
  }
}
