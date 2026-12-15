package com.romrom.chat.stomp.interceptor;

import com.romrom.auth.dto.CustomUserDetails;
import com.romrom.chat.repository.postgres.ChatRoomRepository;
import com.romrom.chat.stomp.properties.WebSocketProperties;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Component;

/**
 * 클라이언트 > 서버 STOMP 목적지 제한 (inbound 전용, 주소 변환 전에 실행)
 * 구독 2종: 참가한 방 /sub/chat.{room|read|update}.{roomId}, 본인 큐 /user/queue/...
 * 발행 1종: /app/... (broker 직접 발행 불가). 거부 > 프레임만 버림 (연결 유지)
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class StompDestinationAuthorizationInterceptor implements ChannelInterceptor {

  private static final Pattern ROOM_DESTINATION_PATTERN = Pattern.compile(
      "/sub/chat\\.(?:room|read|update)\\.([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})");
  // 본인 큐 이름 (와일드카드·하위 경로 불가)
  private static final Pattern USER_QUEUE_NAME_PATTERN = Pattern.compile("[A-Za-z0-9._-]+");
  // 클라이언트가 broker 큐를 지정하는 헤더 접두사
  private static final String BROKER_QUEUE_HEADER_PREFIX = "x-";

  private final ChatRoomRepository chatRoomRepository;
  private final WebSocketProperties webSocketProperties;

  @Override
  public Message<?> preSend(Message<?> message, MessageChannel messageChannel) {
    StompHeaderAccessor accessor = StompHeaderAccessor.wrap(message);
    StompCommand command = accessor.getCommand();
    if (command == StompCommand.SUBSCRIBE) {
      return isSubscribable(accessor) ? removeBrokerQueueHeaders(message, accessor) : drop(accessor);
    }
    if (command == StompCommand.SEND) {
      return isSendable(accessor.getDestination()) ? message : drop(accessor);
    }
    // 클라이언트가 보낸 MESSAGE 프레임 > broker로 넘어가므로 버림
    return command == StompCommand.MESSAGE ? drop(accessor) : message;
  }

  private boolean isSubscribable(StompHeaderAccessor accessor) {
    String destination = accessor.getDestination();
    CustomUserDetails signedInMember = findSignedInMember(accessor);
    if (destination == null || signedInMember == null) {
      return false;
    }
    String userQueuePrefix = webSocketProperties.getUserDestinationPrefix() + "/queue/";
    if (destination.startsWith(userQueuePrefix)) {
      return USER_QUEUE_NAME_PATTERN.matcher(destination.substring(userQueuePrefix.length())).matches();
    }
    Matcher roomDestination = ROOM_DESTINATION_PATTERN.matcher(destination);
    return roomDestination.matches() && chatRoomRepository.isParticipant(
        UUID.fromString(roomDestination.group(1)), signedInMember.getMember().getMemberId());
  }

  private boolean isSendable(String destination) {
    return destination != null
        && destination.startsWith(webSocketProperties.getAppDestinationPrefix() + "/");
  }

  private CustomUserDetails findSignedInMember(StompHeaderAccessor accessor) {
    Map<String, Object> sessionAttributes = accessor.getSessionAttributes();
    return sessionAttributes != null
        && sessionAttributes.get(CustomChannelInterceptor.SESSION_USER_KEY) instanceof CustomUserDetails member
        ? member : null;
  }

  private Message<?> removeBrokerQueueHeaders(Message<?> message, StompHeaderAccessor accessor) {
    accessor.setLeaveMutable(true);
    new ArrayList<>(accessor.toNativeHeaderMap().keySet()).stream()
        .filter(headerName -> headerName.startsWith(BROKER_QUEUE_HEADER_PREFIX))
        .forEach(accessor::removeNativeHeader);
    return MessageBuilder.createMessage(message.getPayload(), accessor.getMessageHeaders());
  }

  private Message<?> drop(StompHeaderAccessor accessor) {
    log.warn("[stomp] rejected {} : sessionId={}, destination={}", accessor.getCommand(), accessor.getSessionId(),
        String.valueOf(accessor.getDestination()).replaceAll("\\p{Cntrl}", "?"));
    return null;
  }
}
