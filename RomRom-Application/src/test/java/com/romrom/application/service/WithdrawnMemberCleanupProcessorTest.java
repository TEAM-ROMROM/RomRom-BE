package com.romrom.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.romrom.ai.repository.mongo.AiUsageHistoryRepository;
import com.romrom.auth.service.FirebaseAccountRemover;
import com.romrom.chat.entity.mongo.ChatMessage;
import com.romrom.chat.entity.mongo.ChatUserState;
import com.romrom.chat.entity.mongo.MessageType;
import com.romrom.chat.repository.mongo.ChatMessageRepository;
import com.romrom.chat.repository.mongo.ChatUserStateRepository;
import com.romrom.chat.service.ChatRoomService;
import com.romrom.common.constant.SanctionType;
import com.romrom.common.constant.WithdrawalCleanupStep;
import com.romrom.common.service.OnlinePresenceService;
import com.romrom.item.repository.mongo.LikeHistoryRepository;
import com.romrom.item.repository.postgres.ItemRepository;
import com.romrom.member.entity.Member;
import com.romrom.member.entity.MemberWithdrawalCleanupTask;
import com.romrom.member.entity.mongo.LoginHistory;
import com.romrom.member.entity.mongo.WithdrawnMemberAccessLog;
import com.romrom.member.repository.MemberRepository;
import com.romrom.member.repository.MemberWithdrawalCleanupTaskRepository;
import com.romrom.member.repository.mongo.LoginHistoryRepository;
import com.romrom.member.repository.mongo.SanctionHistoryRepository;
import com.romrom.member.repository.mongo.WithdrawnMemberAccessLogRepository;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * 탈퇴 외부 정리 작업: 단계별 완료 기록, 실패 단계만 재시도, 5일 한도 (#881)
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class WithdrawnMemberCleanupProcessorTest {

  @Mock private MemberWithdrawalCleanupTaskRepository cleanupTaskRepository;
  @Mock private MemberRepository memberRepository;
  @Mock private ChatRoomService chatRoomService;
  @Mock private ChatMessageRepository chatMessageRepository;
  @Mock private ChatUserStateRepository chatUserStateRepository;
  @Mock private LoginHistoryRepository loginHistoryRepository;
  @Mock private WithdrawnMemberAccessLogRepository withdrawnMemberAccessLogRepository;
  @Mock private SanctionHistoryRepository sanctionHistoryRepository;
  @Mock private AiUsageHistoryRepository aiUsageHistoryRepository;
  @Mock private LikeHistoryRepository likeHistoryRepository;
  @Mock private ItemRepository itemRepository;
  @Mock private MongoTemplate mongoTemplate;
  @Mock private OnlinePresenceService onlinePresenceService;
  @Mock private WithdrawnMemberFileRemover withdrawnMemberFileRemover;
  @Mock private FirebaseAccountRemover firebaseAccountRemover;
  @Mock private org.springframework.context.ApplicationEventPublisher eventPublisher;
  @InjectMocks private WithdrawnMemberCleanupProcessor processor;

  private final UUID memberId = UUID.randomUUID();
  private final UUID opponentId = UUID.randomUUID();
  private final UUID taskId = UUID.randomUUID();

  @Test
  @DisplayName("전 단계 성공 > 작업 행 삭제")
  void deletesTaskWhenEveryStepSucceeds() {
    MemberWithdrawalCleanupTask task = givenTask(EnumSet.allOf(WithdrawalCleanupStep.class), List.of("url-1"));

    processor.process(taskId);

    verify(chatRoomService).deleteAllChatRoomsByMemberId(memberId);
    verify(sanctionHistoryRepository).deleteAllByMemberIdAndSanctionTypeNot(memberId, SanctionType.FORCE_WITHDRAW);
    verify(withdrawnMemberFileRemover).delete("url-1", memberId);
    verify(withdrawnMemberFileRemover).forgetUploadRecords(memberId);
    verify(firebaseAccountRemover).remove("kakao:123", "user@example.com");
    verify(cleanupTaskRepository).delete(task);
  }

  @Test
  @DisplayName("파일·Firebase 실패 > 주소·식별자를 남기고 재시도 예약, 재실행은 남은 단계만")
  void keepsTargetsAndRetriesOnlyFailedSteps() {
    MemberWithdrawalCleanupTask task = givenTask(EnumSet.allOf(WithdrawalCleanupStep.class), List.of("url-1", "url-2"));
    doThrow(new IllegalStateException("storage down")).when(withdrawnMemberFileRemover).delete("url-2", memberId);
    doThrow(new IllegalStateException("firebase down")).when(firebaseAccountRemover).remove(any(), any());

    processor.process(taskId);

    assertEquals(List.of("url-2"), task.getFileUrlList());
    assertEquals("kakao:123", task.getFirebaseUid());
    assertEquals(EnumSet.of(WithdrawalCleanupStep.FILE, WithdrawalCleanupStep.FIREBASE_ACCOUNT),
        task.getPendingStepSet());
    assertEquals(1, task.getAttemptCount());
    verify(cleanupTaskRepository, never()).delete(task);

    org.mockito.Mockito.reset(withdrawnMemberFileRemover, firebaseAccountRemover);
    processor.process(taskId);

    verify(aiUsageHistoryRepository, times(1)).deleteAllByMemberId(memberId);
    verify(withdrawnMemberFileRemover).delete("url-2", memberId);
    verify(cleanupTaskRepository).delete(task);
  }

  @Test
  @DisplayName("다른 실행이 선점 > 아무것도 안 함")
  void skipsWhenAlreadyClaimed() {
    when(cleanupTaskRepository.claim(eq(taskId), any(), any())).thenReturn(0);

    processor.process(taskId);

    verify(cleanupTaskRepository, never()).findById(any());
  }

  @Test
  @DisplayName("같은 이메일로 이미 재가입 > Firebase 계정 삭제 안 함")
  void keepsFirebaseAccountOfRejoinedMember() {
    MemberWithdrawalCleanupTask task = givenTask(EnumSet.of(WithdrawalCleanupStep.FIREBASE_ACCOUNT), List.of());
    when(memberRepository.findByEmail("user@example.com")).thenReturn(Optional.of(new Member()));

    processor.process(taskId);

    verify(firebaseAccountRemover, never()).remove(any(), any());
    verify(cleanupTaskRepository).delete(task);
  }

  @Test
  @DisplayName("채팅 사진 주소는 메시지를 지우기 전에 작업 행에 저장")
  void storesChatImageUrlsBeforeErasing() {
    MemberWithdrawalCleanupTask task = givenTask(EnumSet.of(WithdrawalCleanupStep.CHAT_MESSAGE, WithdrawalCleanupStep.FILE),
        List.of());
    UUID roomId = UUID.randomUUID();
    ChatMessage photo = ChatMessage.builder().chatRoomId(roomId).senderId(memberId).content("사진")
        .type(MessageType.IMAGE).imageUrls(List.of("chat-url")).build();
    when(chatMessageRepository.findAllBySenderId(memberId)).thenReturn(List.of(photo));
    when(chatUserStateRepository.findByChatRoomIdAndMemberIdNot(roomId, memberId))
        .thenReturn(Optional.of(ChatUserState.create(roomId, opponentId)));
    doThrow(new IllegalStateException("mongo down")).when(chatMessageRepository).saveAll(any());

    processor.process(taskId);

    assertEquals(List.of("chat-url"), task.getFileUrlList());
    assertTrue(task.getPendingStepSet().containsAll(
        EnumSet.of(WithdrawalCleanupStep.CHAT_MESSAGE, WithdrawalCleanupStep.FILE)));
    verify(withdrawnMemberFileRemover, never()).delete(any(), any());
  }

  @Test
  @DisplayName("채팅: 사진·위치는 지우고 상대가 남은 방의 글은 유지")
  void erasesMediaButKeepsTextWhileOpponentStays() {
    givenTask(EnumSet.of(WithdrawalCleanupStep.CHAT_MESSAGE), List.of());
    UUID roomId = UUID.randomUUID();
    ChatMessage text = ChatMessage.builder().chatRoomId(roomId).senderId(memberId).content("내일 봐요")
        .type(MessageType.TEXT).build();
    ChatMessage location = ChatMessage.builder().chatRoomId(roomId).senderId(memberId).content("장소")
        .type(MessageType.TEXT).latitude(37.5).longitude(127.0).build();
    when(chatMessageRepository.findAllBySenderId(memberId)).thenReturn(List.of(text, location));
    when(chatUserStateRepository.findByChatRoomIdAndMemberIdNot(roomId, memberId))
        .thenReturn(Optional.of(ChatUserState.create(roomId, opponentId)));

    processor.process(taskId);

    assertNull(text.getDeletedAt());
    assertNull(location.getLatitude());
    assertNotNull(location.getDeletedAt());
  }

  @Test
  @DisplayName("채팅: 상대도 나간 방은 글까지 지움")
  void erasesTextWhenNobodyRemains() {
    givenTask(EnumSet.of(WithdrawalCleanupStep.CHAT_MESSAGE), List.of());
    UUID roomId = UUID.randomUUID();
    ChatMessage text = ChatMessage.builder().chatRoomId(roomId).senderId(memberId).content("내일 봐요")
        .type(MessageType.TEXT).build();
    ChatUserState removedOpponentState = ChatUserState.create(roomId, opponentId);
    removedOpponentState.removeRoom();
    when(chatMessageRepository.findAllBySenderId(memberId)).thenReturn(List.of(text));
    when(chatUserStateRepository.findByChatRoomIdAndMemberIdNot(roomId, memberId))
        .thenReturn(Optional.of(removedOpponentState));

    processor.process(taskId);

    assertEquals(ChatMessage.DELETED_MESSAGE_PLACEHOLDER, text.getContent());
  }

  @Test
  @DisplayName("접속 기록: 3개월 안 된 시각·IP만 같은 ID로 분리 저장 > 원본 삭제")
  void separatesRecentAccessLogs() {
    givenTask(EnumSet.of(WithdrawalCleanupStep.ACCESS_LOG), List.of());
    LocalDateTime recentLoginAt = LocalDateTime.now().minusDays(10);
    LoginHistory recent = LoginHistory.builder().loginHistoryId("recent").memberId(memberId).loginAt(recentLoginAt)
        .ipAddress("203.0.113.7").userAgent("Dart").build();
    LoginHistory expired = LoginHistory.builder().loginHistoryId("old").memberId(memberId)
        .loginAt(LocalDateTime.now().minusMonths(4)).ipAddress("203.0.113.8").build();
    when(loginHistoryRepository.findAllByMemberId(memberId)).thenReturn(List.of(recent, expired));

    processor.process(taskId);

    @SuppressWarnings("unchecked")
    ArgumentCaptor<List<WithdrawnMemberAccessLog>> accessLogCaptor = ArgumentCaptor.forClass(List.class);
    verify(withdrawnMemberAccessLogRepository).saveAll(accessLogCaptor.capture());
    assertEquals(1, accessLogCaptor.getValue().size());
    assertEquals("recent", accessLogCaptor.getValue().get(0).getWithdrawnMemberAccessLogId());
    assertEquals(recentLoginAt.plusMonths(3), accessLogCaptor.getValue().get(0).getExpireAt());
    verify(loginHistoryRepository).deleteAll(List.of(recent, expired));
  }

  @Test
  @DisplayName("5일 넘게 남은 작업 > 행은 지우지 않고 재시도 대상으로 유지 (개인정보 없는 로그만)")
  void keepsOverdueTaskForRetry() {
    MemberWithdrawalCleanupTask task = givenTask(EnumSet.of(WithdrawalCleanupStep.FILE), List.of("url-1"));
    when(cleanupTaskRepository.findByCreatedDateBefore(any())).thenReturn(List.of(task));

    processor.reportOverdueTasks();

    verify(cleanupTaskRepository, org.mockito.Mockito.never()).delete(any(MemberWithdrawalCleanupTask.class));
    verify(cleanupTaskRepository, org.mockito.Mockito.never()).deleteAll(any());
  }

  @Test
  @DisplayName("남은 회원까지 방을 나감 > 채팅·파일 단계만 담은 작업 저장")
  void createsChatErasureTaskWhenRoomAbandoned() {
    ArgumentCaptor<MemberWithdrawalCleanupTask> taskCaptor = ArgumentCaptor.forClass(MemberWithdrawalCleanupTask.class);
    when(cleanupTaskRepository.save(taskCaptor.capture())).thenAnswer(invocation -> invocation.getArgument(0));

    processor.onRoomAbandoned(new com.romrom.common.event.WithdrawnMemberRoomAbandonedEvent(memberId));

    assertEquals(memberId, taskCaptor.getValue().getMemberId());
    assertEquals(EnumSet.of(WithdrawalCleanupStep.CHAT_MESSAGE, WithdrawalCleanupStep.FILE),
        taskCaptor.getValue().getPendingStepSet());
  }

  private MemberWithdrawalCleanupTask givenTask(EnumSet<WithdrawalCleanupStep> steps, List<String> fileUrls) {
    MemberWithdrawalCleanupTask task = MemberWithdrawalCleanupTask.create(memberId, "user@example.com", "kakao:123",
        fileUrls, steps, LocalDateTime.now());
    ReflectionTestUtils.setField(task, "memberWithdrawalCleanupTaskId", taskId);
    when(cleanupTaskRepository.claim(eq(taskId), any(), any())).thenReturn(1);
    when(cleanupTaskRepository.findById(taskId)).thenReturn(Optional.of(task));
    when(cleanupTaskRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    return task;
  }
}
