package com.romrom.application.service;

import com.romrom.ai.repository.mongo.AiUsageHistoryRepository;
import com.romrom.application.event.WithdrawalCleanupRequestedEvent;
import com.romrom.auth.service.FirebaseAccountRemover;
import com.romrom.chat.entity.mongo.ChatMessage;
import com.romrom.chat.entity.mongo.ChatUserState;
import com.romrom.chat.repository.mongo.ChatMessageRepository;
import com.romrom.chat.repository.mongo.ChatUserStateRepository;
import com.romrom.chat.service.ChatRoomService;
import com.romrom.common.constant.SanctionType;
import com.romrom.common.constant.WithdrawalCleanupStep;
import com.romrom.common.entity.mongo.UserActivityEvent;
import com.romrom.common.event.WithdrawnMemberRoomAbandonedEvent;
import com.romrom.common.service.OnlinePresenceService;
import com.romrom.item.entity.postgres.Item;
import com.romrom.item.repository.mongo.LikeHistoryRepository;
import com.romrom.item.repository.postgres.ItemRepository;
import com.romrom.member.entity.MemberWithdrawalCleanupTask;
import com.romrom.member.entity.mongo.LoginHistory;
import com.romrom.member.entity.mongo.WithdrawnMemberAccessLog;
import com.romrom.member.repository.MemberRepository;
import com.romrom.member.repository.MemberWithdrawalCleanupTaskRepository;
import com.romrom.member.repository.mongo.LoginHistoryRepository;
import com.romrom.member.repository.mongo.SanctionHistoryRepository;
import com.romrom.member.repository.mongo.WithdrawnMemberAccessLogRepository;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import com.romrom.application.config.WithdrawalCleanupExecutorConfig;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Async;
import org.springframework.context.event.EventListener;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 탈퇴 정리 작업 실행: MongoDB, Redis, 파일, Firebase (#881)
 * 작업 선점 > 남은 단계 실행 > 성공한 단계만 제거 > 전부 끝나면 행 삭제, 실패하면 재시도 예약
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class WithdrawnMemberCleanupProcessor {

  // 실행 중 다른 실행이 같은 작업을 잡지 않는 시간
  private static final Duration CLAIM_LEASE_DURATION = Duration.ofMinutes(10);

  private final MemberWithdrawalCleanupTaskRepository cleanupTaskRepository;
  private final MemberRepository memberRepository;
  private final ChatRoomService chatRoomService;
  private final ChatMessageRepository chatMessageRepository;
  private final ChatUserStateRepository chatUserStateRepository;
  private final LoginHistoryRepository loginHistoryRepository;
  private final WithdrawnMemberAccessLogRepository withdrawnMemberAccessLogRepository;
  private final SanctionHistoryRepository sanctionHistoryRepository;
  private final AiUsageHistoryRepository aiUsageHistoryRepository;
  private final LikeHistoryRepository likeHistoryRepository;
  private final ItemRepository itemRepository;
  private final MongoTemplate mongoTemplate;
  private final OnlinePresenceService onlinePresenceService;
  private final WithdrawnMemberFileRemover withdrawnMemberFileRemover;
  private final FirebaseAccountRemover firebaseAccountRemover;
  private final ApplicationEventPublisher eventPublisher;

  // 탈퇴 커밋 직후 1회 실행 (전용 스레드풀: 응답은 DB 커밋까지만 기다림)
  @Async(WithdrawalCleanupExecutorConfig.EXECUTOR_NAME)
  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  public void onCleanupRequested(WithdrawalCleanupRequestedEvent event) {
    processSafely(event.cleanupTaskId());
  }

  // 남은 회원까지 방을 나감 > 탈퇴 회원 메시지 파기 작업 저장 (나가기와 같은 트랜잭션)
  @EventListener
  public void onRoomAbandoned(WithdrawnMemberRoomAbandonedEvent event) {
    MemberWithdrawalCleanupTask task = cleanupTaskRepository.save(MemberWithdrawalCleanupTask.create(
        event.withdrawnMemberId(), null, null, List.of(),
        EnumSet.of(WithdrawalCleanupStep.CHAT_MESSAGE, WithdrawalCleanupStep.FILE), LocalDateTime.now()));
    eventPublisher.publishEvent(new WithdrawalCleanupRequestedEvent(task.getMemberWithdrawalCleanupTaskId()));
  }

  // 실행 시각이 된 작업 재시도
  public void retryDueTasks() {
    cleanupTaskRepository.findByNextAttemptAtLessThanEqual(LocalDateTime.now())
        .forEach(task -> processSafely(task.getMemberWithdrawalCleanupTaskId()));
  }

  /**
   * 보관 한도(5일) 초과 작업 알림: 행은 지우지 않고 재시도 유지 (남은 단계·주소 수만 error 로그, 식별 정보 없음)
   */
  public void reportOverdueTasks() {
    // 스케줄 간격을 감안해 1시간 일찍 알림
    LocalDateTime threshold = LocalDateTime.now()
        .minusDays(MemberWithdrawalCleanupTask.MAXIMUM_RETENTION_DAYS)
        .plusHours(1);
    for (MemberWithdrawalCleanupTask task : cleanupTaskRepository.findByCreatedDateBefore(threshold)) {
      log.error("[member withdrawal] cleanup overdue : taskId={}, pendingSteps={}, remainingFileCount={}",
          task.getMemberWithdrawalCleanupTaskId(), task.getPendingStepSet(), task.getFileUrlList().size());
    }
  }

  public void process(UUID cleanupTaskId) {
    LocalDateTime now = LocalDateTime.now();
    if (cleanupTaskRepository.claim(cleanupTaskId, now, now.plus(CLAIM_LEASE_DURATION)) == 0) {
      return;
    }
    cleanupTaskRepository.findById(cleanupTaskId).ifPresent(this::runPendingSteps);
  }

  private void processSafely(UUID cleanupTaskId) {
    try {
      process(cleanupTaskId);
    } catch (RuntimeException processFailure) {
      log.error("[member withdrawal] cleanup task failed : taskId={}", cleanupTaskId, processFailure);
    }
  }

  // 단계별 실패 격리, 성공한 단계는 바로 저장
  private void runPendingSteps(MemberWithdrawalCleanupTask task) {
    for (WithdrawalCleanupStep step : task.getPendingStepSet()) {
      try {
        if (runStep(task, step)) {
          task.completeStep(step);
        }
        task = cleanupTaskRepository.save(task);
      } catch (RuntimeException stepFailure) {
        log.error("[member withdrawal] cleanup failed : step={}, memberId={}", step, task.getMemberId(), stepFailure);
      }
    }
    if (task.isFinished()) {
      cleanupTaskRepository.delete(task);
      return;
    }
    task.scheduleRetry(LocalDateTime.now());
    cleanupTaskRepository.save(task);
  }

  // true > 단계 완료, false > 다음 실행에서 다시
  private boolean runStep(MemberWithdrawalCleanupTask task, WithdrawalCleanupStep step) {
    UUID memberId = task.getMemberId();
    switch (step) {
      case CHAT_ROOM_EXIT -> chatRoomService.deleteAllChatRoomsByMemberId(memberId);
      case CHAT_MESSAGE -> {
        if (task.getPendingStepSet().contains(WithdrawalCleanupStep.CHAT_ROOM_EXIT)) {
          return false;
        }
        eraseChatMessages(task);
      }
      case ACCESS_LOG -> separateAccessLogs(memberId);
      // 강제 탈퇴 기록(FORCE_WITHDRAW)만 유지
      case SANCTION_HISTORY ->
          sanctionHistoryRepository.deleteAllByMemberIdAndSanctionTypeNot(memberId, SanctionType.FORCE_WITHDRAW);
      case AI_USAGE_HISTORY -> aiUsageHistoryRepository.deleteAllByMemberId(memberId);
      case LIKE_HISTORY -> deleteLikeHistories(memberId);
      case ACTIVITY_EVENT -> unlinkActivityEvents(memberId);
      case ONLINE_PRESENCE -> onlinePresenceService.markOffline(memberId);
      case FILE -> {
        if (task.getPendingStepSet().contains(WithdrawalCleanupStep.CHAT_MESSAGE)) {
          return false;
        }
        deleteFiles(task);
        // 업로드 기록(image:uploader)은 파일 삭제 여부와 무관하게 회원과의 연결 제거
        withdrawnMemberFileRemover.forgetUploadRecords(task.getMemberId());
        return task.getFileUrlList().isEmpty();
      }
      case FIREBASE_ACCOUNT -> removeFirebaseAccount(task);
    }
    return true;
  }

  // 파일 주소별 삭제, 실패한 주소만 작업에 남김 (채팅 메시지 파기 이후)
  private void deleteFiles(MemberWithdrawalCleanupTask task) {
    List<String> remainingFileUrls = new ArrayList<>();
    for (String fileUrl : task.getFileUrlList()) {
      try {
        withdrawnMemberFileRemover.delete(fileUrl, task.getMemberId());
      } catch (RuntimeException deleteFailure) {
        remainingFileUrls.add(fileUrl);
        log.error("[member withdrawal] file delete failed : memberId={}", task.getMemberId(), deleteFailure);
      }
    }
    task.replaceFileUrls(remainingFileUrls);
  }

  // 같은 이메일·uid로 이미 재가입했으면 새 계정의 것이므로 유지
  private void removeFirebaseAccount(MemberWithdrawalCleanupTask task) {
    boolean isRejoined = (task.getEmail() != null && memberRepository.findByEmail(task.getEmail()).isPresent())
        || (task.getFirebaseUid() != null
        && memberRepository.findByFirebaseUid(task.getFirebaseUid()).isPresent());
    if (!isRejoined) {
      firebaseAccountRemover.remove(task.getFirebaseUid(), task.getEmail());
    }
  }

  /**
   * 3개월 안 된 시각·IP만 분리 저장 > 원본 전부 삭제 (저장 실패 시 원본 유지, 같은 ID라 재실행해도 1건)
   */
  private void separateAccessLogs(UUID memberId) {
    List<LoginHistory> loginHistories = loginHistoryRepository.findAllByMemberId(memberId);
    LocalDateTime retentionStart = LocalDateTime.now().minusMonths(WithdrawnMemberAccessLog.RETENTION_MONTHS);
    List<WithdrawnMemberAccessLog> retainedAccessLogs = loginHistories.stream()
        .filter(loginHistory -> loginHistory.getLoginAt() != null && loginHistory.getLoginAt().isAfter(retentionStart))
        .map(WithdrawnMemberAccessLog::from)
        .toList();
    withdrawnMemberAccessLogRepository.saveAll(retainedAccessLogs);
    loginHistoryRepository.deleteAll(loginHistories);
  }

  // 내가 누른 좋아요 + 내 물품(삭제 표시 포함)에 남은 좋아요
  private void deleteLikeHistories(UUID memberId) {
    likeHistoryRepository.deleteAllByMemberId(memberId);
    List<UUID> itemIds = itemRepository.findByMemberMemberId(memberId).stream().map(Item::getItemId).toList();
    if (!itemIds.isEmpty()) {
      likeHistoryRepository.deleteAllByItemIdIn(itemIds);
    }
  }

  // 활동 지표는 유지, 회원 연결만 제거
  private void unlinkActivityEvents(UUID memberId) {
    mongoTemplate.updateMulti(Query.query(Criteria.where("memberId").is(memberId)),
        new Update().unset("memberId"), UserActivityEvent.class);
  }

  /**
   * 보낸 메시지의 사진·위치·약속·삭제 원본 파기, 상대도 나간 방은 글까지 파기
   * 상대가 남은 방의 글은 상대방 대화 기록이라 유지 (보낸 사람은 비식별)
   * 사진 주소는 메시지를 지우기 전에 작업 행에 저장
   */
  private void eraseChatMessages(MemberWithdrawalCleanupTask task) {
    UUID memberId = task.getMemberId();
    Map<UUID, Boolean> isAbandonedByRoomId = new HashMap<>();
    List<ChatMessage> erasedMessages = new ArrayList<>();
    List<String> imageUrls = new ArrayList<>();
    for (ChatMessage chatMessage : chatMessageRepository.findAllBySenderId(memberId)) {
      boolean isRoomAbandoned = isAbandonedByRoomId.computeIfAbsent(chatMessage.getChatRoomId(),
          roomId -> chatUserStateRepository.findByChatRoomIdAndMemberIdNot(roomId, memberId)
              .map(ChatUserState::isDeleted)
              .orElse(true));
      if (!isRoomAbandoned && !hasSensitiveContent(chatMessage)) {
        continue;
      }
      if (chatMessage.getImageUrls() != null) {
        imageUrls.addAll(chatMessage.getImageUrls());
      }
      erasedMessages.add(chatMessage);
    }
    if (!imageUrls.isEmpty()) {
      task.addFileUrls(imageUrls);
      cleanupTaskRepository.save(task);
    }
    erasedMessages.forEach(ChatMessage::erasePermanently);
    chatMessageRepository.saveAll(erasedMessages);
  }

  private boolean hasSensitiveContent(ChatMessage chatMessage) {
    boolean hasImages = chatMessage.getImageUrls() != null && !chatMessage.getImageUrls().isEmpty();
    boolean hasLocation = chatMessage.getLatitude() != null || chatMessage.getLongitude() != null;
    return hasImages || hasLocation || chatMessage.hasAppointment()
        || chatMessage.isDeleted() || chatMessage.isHidden();
  }
}
