package com.romrom.chat.stomp.interceptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.romrom.auth.dto.CustomUserDetails;
import com.romrom.chat.repository.postgres.ChatRoomRepository;
import com.romrom.chat.stomp.properties.WebSocketProperties;
import com.romrom.member.entity.Member;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;

// STOMP 목적지: 참가한 방 구독, 본인 큐 구독, /app 발행만 허용
class StompDestinationAuthorizationTest {

  private final UUID memberId = UUID.randomUUID();
  private final UUID myRoomId = UUID.randomUUID();
  private final UUID otherRoomId = UUID.randomUUID();
  private final ChatRoomRepository chatRoomRepository = mock(ChatRoomRepository.class);
  private StompDestinationAuthorizationInterceptor interceptor;

  @BeforeEach
  void setUp() {
    WebSocketProperties webSocketProperties = mock(WebSocketProperties.class);
    lenient().when(webSocketProperties.getAppDestinationPrefix()).thenReturn("/app");
    lenient().when(webSocketProperties.getUserDestinationPrefix()).thenReturn("/user");
    when(chatRoomRepository.isParticipant(myRoomId, memberId)).thenReturn(true);
    interceptor = new StompDestinationAuthorizationInterceptor(chatRoomRepository, webSocketProperties);
  }

  @ParameterizedTest
  @ValueSource(strings = {"room", "read", "update"})
  void participantSubscribesToOwnRoom(String topic) {
    assertThat(isDelivered(StompCommand.SUBSCRIBE, "/sub/chat." + topic + "." + myRoomId)).isTrue();
    assertThat(isDelivered(StompCommand.SUBSCRIBE, "/sub/chat." + topic + "." + otherRoomId)).isFalse();
  }

  @Test
  void ownUserQueueAndAppSendAreAllowed() {
    assertThat(isDelivered(StompCommand.SUBSCRIBE, "/user/queue/chat.recommend." + myRoomId)).isTrue();
    assertThat(isDelivered(StompCommand.SEND, "/app/chat.send")).isTrue();
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "/exchange/chat.exchange/chat.room.#", "/topic/chat.room.#", "/queue/chat.recommend.1", "/sub/chat.room.#",
      "/sub/chat.room.*", "/sub/#", "/amq/queue/anything", "/user/someone@example.com/queue/x"
  })
  void brokerDestinationsCannotBeSubscribed(String destination) {
    assertThat(isDelivered(StompCommand.SUBSCRIBE, destination)).isFalse();
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "/exchange/chat.exchange/chat.room.1", "/sub/chat.room.1", "/topic/x", "/queue/x",
      "/user/someone@example.com/queue/chat.recommend.1", "/app", "/application/x"
  })
  void onlyApplicationDestinationsCanBeSentTo(String destination) {
    assertThat(isDelivered(StompCommand.SEND, destination)).isFalse();
    assertThat(isDelivered(StompCommand.MESSAGE, destination)).isFalse();
  }

  @Test
  void subscribeWithoutSignedInSessionIsDropped() {
    StompHeaderAccessor accessor = accessor(StompCommand.SUBSCRIBE, "/sub/chat.room." + myRoomId);
    accessor.setSessionAttributes(new HashMap<>());
    assertThat(interceptor.preSend(message(accessor), null)).isNull();
  }

  @Test
  void queueNameHeadersFromTheClientAreRemoved() {
    StompHeaderAccessor accessor = accessor(StompCommand.SUBSCRIBE, "/sub/chat.room." + myRoomId);
    accessor.setNativeHeader("x-queue-name", "someone-else");
    Message<?> delivered = interceptor.preSend(message(accessor), null);
    assertThat(StompHeaderAccessor.wrap(delivered).getFirstNativeHeader("x-queue-name")).isNull();
  }

  @Test
  void connectAndUnsubscribePassThrough() {
    assertThat(isDelivered(StompCommand.CONNECT, null)).isTrue();
    assertThat(isDelivered(StompCommand.UNSUBSCRIBE, null)).isTrue();
  }

  private boolean isDelivered(StompCommand command, String destination) {
    return interceptor.preSend(message(accessor(command, destination)), null) != null;
  }

  private StompHeaderAccessor accessor(StompCommand command, String destination) {
    StompHeaderAccessor accessor = StompHeaderAccessor.create(command);
    if (destination != null) {
      accessor.setDestination(destination);
    }
    Map<String, Object> sessionAttributes = new HashMap<>();
    sessionAttributes.put(CustomChannelInterceptor.SESSION_USER_KEY,
        new CustomUserDetails(Member.builder().memberId(memberId).build()));
    accessor.setSessionAttributes(sessionAttributes);
    accessor.setLeaveMutable(true);
    return accessor;
  }

  private Message<byte[]> message(StompHeaderAccessor accessor) {
    return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
  }
}
