package com.romrom.application.service;

import com.romrom.application.event.WithdrawalCleanupRequestedEvent;
import com.romrom.common.constant.OriginalType;
import com.romrom.common.constant.WithdrawalCleanupStep;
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
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 탈퇴 회원 PostgreSQL 기록: 파기, 자유 입력 비우기, 회원 행 비식별 (#881)
 * 호출 측 탈퇴 트랜잭션 안에서 실행 > MongoDB·파일·Firebase는 같은 트랜잭션에 작업으로 저장해 커밋 후 정리
 * 탈퇴 회원 대상 신고는 여기서 지우지 않음 (탈퇴 후 1년 뒤 WithdrawnMemberReportRetentionService 가 파기)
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
  private final MemberWithdrawalCleanupTaskRepository cleanupTaskRepository;
  private final ApplicationEventPublisher eventPublisher;

  /**
   * 식별자 확보 > 물품 내용 삭제 > 부가 기록 삭제 > 외부 정리 작업 저장 > 회원 행 비식별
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

    // 외부 정리 작업 (식별자 삭제 전 값 보관)
    MemberWithdrawalCleanupTask cleanupTask = cleanupTaskRepository.save(MemberWithdrawalCleanupTask.create(
        memberId, email, firebaseUid, fileUrls, EnumSet.allOf(WithdrawalCleanupStep.class), LocalDateTime.now()));

    member.eraseWithdrawnPersonalData();
    eventPublisher.publishEvent(new WithdrawalCleanupRequestedEvent(cleanupTask.getMemberWithdrawalCleanupTaskId()));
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
}
