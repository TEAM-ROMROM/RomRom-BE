package com.romrom.application.service;

import com.romrom.ai.repository.mongo.AiUsageHistoryRepository;
import com.romrom.application.event.MemberWithdrawnEvent;
import com.romrom.auth.service.FirebaseAccountRemover;
import com.romrom.chat.entity.mongo.ChatMessage;
import com.romrom.chat.entity.mongo.ChatUserState;
import com.romrom.chat.repository.mongo.ChatMessageRepository;
import com.romrom.chat.repository.mongo.ChatUserStateRepository;
import com.romrom.common.entity.mongo.UserActivityEvent;
import com.romrom.common.service.OnlinePresenceService;
import com.romrom.item.repository.mongo.LikeHistoryRepository;
import com.romrom.member.entity.mongo.LoginHistory;
import com.romrom.member.entity.mongo.WithdrawnMemberAccessLog;
import com.romrom.member.repository.mongo.LoginHistoryRepository;
import com.romrom.member.repository.mongo.WithdrawnMemberAccessLogRepository;
import com.romrom.storage.dto.StorageRequest;
import com.romrom.storage.service.StorageService;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 탈퇴 커밋 후 정리: MongoDB, Redis, 파일, Firebase (#881)
 * 롤백 불가 저장소라 커밋 확정 뒤 실행, 단계별 실패 격리 (실패 > error 로그, 수동 확인 필요)
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class WithdrawnMemberExternalDataCleaner {

  private final LoginHistoryRepository loginHistoryRepository;
  private final WithdrawnMemberAccessLogRepository withdrawnMemberAccessLogRepository;
  private final AiUsageHistoryRepository aiUsageHistoryRepository;
  private final LikeHistoryRepository likeHistoryRepository;
  private final ChatMessageRepository chatMessageRepository;
  private final ChatUserStateRepository chatUserStateRepository;
  private final MongoTemplate mongoTemplate;
  private final OnlinePresenceService onlinePresenceService;
  private final StorageService storageService;
  private final FirebaseAccountRemover firebaseAccountRemover;

  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
  public void onMemberWithdrawn(MemberWithdrawnEvent event) {
    UUID memberId = event.memberId();
    List<String> fileUrls = new ArrayList<>(event.fileUrls());

    runStep("access log", memberId, () -> separateAccessLogs(memberId));
    runStep("ai usage history", memberId, () -> aiUsageHistoryRepository.deleteAllByMemberId(memberId));
    runStep("like history", memberId, () -> likeHistoryRepository.deleteAllByMemberId(memberId));
    runStep("activity event", memberId, () -> unlinkActivityEvents(memberId));
    runStep("chat message", memberId, () -> eraseChatMessages(memberId, fileUrls));
    runStep("online presence", memberId, () -> onlinePresenceService.markOffline(memberId));
    // 파일 주소별 삭제 (1건 실패가 나머지를 막지 않음)
    fileUrls.forEach(fileUrl -> runStep("file", memberId,
        () -> storageService.deleteImages(StorageRequest.builder().imageUrls(List.of(fileUrl)).build())));
    runStep("firebase account", memberId,
        () -> firebaseAccountRemover.remove(event.firebaseUid(), event.email()));
  }

  private void runStep(String stepName, UUID memberId, Runnable cleanupStep) {
    try {
      cleanupStep.run();
    } catch (RuntimeException stepFailure) {
      log.error("[member withdrawal] cleanup failed : step={}, memberId={}", stepName, memberId, stepFailure);
    }
  }

  /**
   * 3개월 안 된 시각·IP만 분리 저장 > 원본 전부 삭제 (저장 실패 시 원본 유지)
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

  // 활동 지표는 유지, 회원 연결만 제거
  private void unlinkActivityEvents(UUID memberId) {
    mongoTemplate.updateMulti(Query.query(Criteria.where("memberId").is(memberId)),
        new Update().unset("memberId"), UserActivityEvent.class);
  }

  /**
   * 보낸 메시지의 사진·위치·약속·삭제 원본 파기, 상대도 나간 방은 글까지 파기
   * 상대가 남은 방의 글은 상대방 대화 기록이라 유지 (보낸 사람은 비식별)
   */
  private void eraseChatMessages(UUID memberId, List<String> fileUrls) {
    Map<UUID, Boolean> isAbandonedByRoomId = new HashMap<>();
    List<ChatMessage> erasedMessages = new ArrayList<>();
    for (ChatMessage chatMessage : chatMessageRepository.findAllBySenderId(memberId)) {
      boolean isRoomAbandoned = isAbandonedByRoomId.computeIfAbsent(chatMessage.getChatRoomId(),
          roomId -> chatUserStateRepository.findByChatRoomIdAndMemberIdNot(roomId, memberId)
              .map(ChatUserState::isDeleted)
              .orElse(true));
      if (!isRoomAbandoned && !hasSensitiveContent(chatMessage)) {
        continue;
      }
      if (chatMessage.getImageUrls() != null) {
        fileUrls.addAll(chatMessage.getImageUrls());
      }
      chatMessage.erasePermanently();
      erasedMessages.add(chatMessage);
    }
    chatMessageRepository.saveAll(erasedMessages);
  }

  private boolean hasSensitiveContent(ChatMessage chatMessage) {
    boolean hasImages = chatMessage.getImageUrls() != null && !chatMessage.getImageUrls().isEmpty();
    boolean hasLocation = chatMessage.getLatitude() != null || chatMessage.getLongitude() != null;
    return hasImages || hasLocation || chatMessage.hasAppointment()
        || chatMessage.isDeleted() || chatMessage.isHidden();
  }
}
