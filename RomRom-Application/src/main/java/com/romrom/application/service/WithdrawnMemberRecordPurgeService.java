package com.romrom.application.service;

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
import com.romrom.report.repository.ChatMessageReportRepository;
import com.romrom.report.repository.ItemReportRepository;
import com.romrom.report.repository.MemberReportRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 탈퇴 회원 PostgreSQL 기록: 파기, 자유 입력 비우기, 회원 행 비식별 (#881)
 * 호출 측 탈퇴 트랜잭션 안에서 실행 > MongoDB·파일·Firebase는 커밋 후 이벤트로 정리
 */
@Service
@RequiredArgsConstructor
public class WithdrawnMemberRecordPurgeService {

  private final ItemRepository itemRepository;
  private final TradeRequestHistoryRepository tradeRequestHistoryRepository;
  private final TradeReviewRepository tradeReviewRepository;
  private final ViewHistoryRepository viewHistoryRepository;
  private final UserInteractionScoreRepository userInteractionScoreRepository;
  private final ItemPromotionHistoryRepository itemPromotionHistoryRepository;
  private final EmbeddingRepository embeddingRepository;
  private final MemberBlockRepository memberBlockRepository;
  private final FcmTokenRepository fcmTokenRepository;
  private final NotificationHistoryRepository notificationHistoryRepository;
  private final PushCampaignOpenRepository pushCampaignOpenRepository;
  private final MemberReportRepository memberReportRepository;
  private final ItemReportRepository itemReportRepository;
  private final ChatMessageReportRepository chatMessageReportRepository;
  private final ApplicationEventPublisher eventPublisher;

  /**
   * 식별자 확보 > 물품 내용 삭제 > 부가 기록 삭제 > 대상 신고 삭제 > 회원 행 비식별 > 외부 정리 요청
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void purge(Member member) {
    UUID memberId = member.getMemberId();
    String email = member.getEmail();
    String firebaseUid = member.getFirebaseUid();
    List<String> fileUrls = new ArrayList<>();
    if (member.getProfileUrl() != null) {
      fileUrls.add(member.getProfileUrl());
    }

    // 물품 (설명, 거래 위치, 사진), 물품명·카테고리는 상대방 교환 내역용 유지
    fileUrls.addAll(eraseItemContents(memberId));

    // 본인 이용 기록
    deleteUsageRecords(member);

    // 상대방 기록에 남는 자유 입력 (요청 메시지, 후기 한마디)
    tradeRequestHistoryRepository.eraseRequestMessagesBySenderId(memberId);
    tradeReviewRepository.eraseReviewCommentsByReviewerId(memberId);

    // 탈퇴 회원 대상 신고 (법정 보관 의무 미확인 > 파기)
    deleteReportsAgainst(member);

    member.eraseWithdrawnPersonalData();
    eventPublisher.publishEvent(new MemberWithdrawnEvent(memberId, email, firebaseUid, fileUrls));
  }

  private List<String> eraseItemContents(UUID memberId) {
    List<String> imageUrls = new ArrayList<>();
    for (Item item : itemRepository.findByMemberMemberId(memberId)) {
      item.getItemImages().stream().map(ItemImage::getImageUrl).forEach(imageUrls::add);
      item.getItemImages().clear();
      item.setItemDescription(null);
      item.setLocation(null);
      item.replaceTradeLocationArea(null, null, null, null);
    }
    return imageUrls;
  }

  private void deleteUsageRecords(Member member) {
    UUID memberId = member.getMemberId();
    fcmTokenRepository.deleteAll(fcmTokenRepository.findAllByMember(member));
    notificationHistoryRepository.deleteAllByMember(member);
    pushCampaignOpenRepository.deleteAllByMemberId(memberId);
    memberBlockRepository.deleteAll(memberBlockRepository.findAllInvolvingMember(memberId));
    viewHistoryRepository.deleteAllByMemberMemberId(memberId);
    userInteractionScoreRepository.deleteAll(userInteractionScoreRepository.findByMemberMemberId(memberId));
    itemPromotionHistoryRepository.deleteAllByMemberMemberId(memberId);
    embeddingRepository.deleteByOriginalIdAndOriginalType(memberId, OriginalType.CATEGORY);
  }

  private void deleteReportsAgainst(Member member) {
    memberReportRepository.deleteAll(memberReportRepository.findByTargetMemberOrderByCreatedDateDesc(member));
    itemReportRepository.deleteAll(
        itemReportRepository.findByItemMemberOrderByCreatedDateDesc(member, Pageable.unpaged()).getContent());
    chatMessageReportRepository.deleteAll(chatMessageReportRepository.findAllByTargetMember(member));
  }
}
