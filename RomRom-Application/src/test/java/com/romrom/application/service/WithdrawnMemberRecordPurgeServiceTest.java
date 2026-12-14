package com.romrom.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.romrom.application.event.MemberWithdrawnEvent;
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
import com.romrom.member.repository.MemberBlockRepository;
import com.romrom.notification.repository.FcmTokenRepository;
import com.romrom.notification.repository.NotificationHistoryRepository;
import com.romrom.notification.repository.PushCampaignOpenRepository;
import com.romrom.report.entity.ItemReport;
import com.romrom.report.entity.MemberReport;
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
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

/**
 * 탈퇴 회원 PostgreSQL 기록 파기·비식별과 외부 저장소 정리 이벤트 (#881)
 */
@ExtendWith(MockitoExtension.class)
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
  @Mock private ApplicationEventPublisher eventPublisher;
  @InjectMocks private WithdrawnMemberRecordPurgeService withdrawnMemberRecordPurgeService;

  private final UUID memberId = UUID.randomUUID();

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
    stubNoReports();

    withdrawnMemberRecordPurgeService.purge(buildMember());

    assertEquals("자전거", item.getItemName());
    assertNull(item.getItemDescription());
    assertNull(item.getLocation());
    assertNull(item.getTradeSiDo());
    assertTrue(item.getItemImages().isEmpty());
  }

  @Test
  @DisplayName("이벤트 > 비식별 전 이메일·firebaseUid와 삭제할 파일 주소 전달")
  void publishesIdentifiersCapturedBeforeErasure() {
    Item item = Item.builder()
        .itemName("자전거")
        .itemImages(new ArrayList<>(List.of(ItemImage.builder().imageUrl("https://files/item.jpg").build())))
        .build();
    when(itemRepository.findByMemberMemberId(memberId)).thenReturn(List.of(item));
    stubNoReports();
    Member member = buildMember();

    withdrawnMemberRecordPurgeService.purge(member);

    ArgumentCaptor<MemberWithdrawnEvent> eventCaptor = ArgumentCaptor.forClass(MemberWithdrawnEvent.class);
    verify(eventPublisher).publishEvent(eventCaptor.capture());
    MemberWithdrawnEvent event = eventCaptor.getValue();
    assertEquals(memberId, event.memberId());
    assertEquals("user@example.com", event.email());
    assertEquals("kakao:123", event.firebaseUid());
    assertEquals(List.of("https://files/profile.jpg", "https://files/item.jpg"), event.fileUrls());
    assertNull(member.getEmail());
  }

  @Test
  @DisplayName("부가 기록 삭제: 푸시 토큰·알림·차단·조회·관심·롬업·카테고리 임베딩, 자유 입력 비우기, 대상 신고 삭제")
  void deletesSideRecords() {
    Member member = buildMember();
    MemberReport memberReport = new MemberReport();
    ItemReport itemReport = new ItemReport();
    when(memberReportRepository.findByTargetMemberOrderByCreatedDateDesc(member)).thenReturn(List.of(memberReport));
    when(itemReportRepository.findByItemMemberOrderByCreatedDateDesc(member, Pageable.unpaged()))
        .thenReturn(new PageImpl<>(List.of(itemReport)));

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
    verify(memberReportRepository).deleteAll(List.of(memberReport));
    verify(itemReportRepository).deleteAll(List.of(itemReport));
    verify(chatMessageReportRepository).deleteAll(List.of());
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

  private void stubNoReports() {
    when(itemReportRepository.findByItemMemberOrderByCreatedDateDesc(
        org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
        .thenReturn(new PageImpl<>(List.of()));
  }
}
