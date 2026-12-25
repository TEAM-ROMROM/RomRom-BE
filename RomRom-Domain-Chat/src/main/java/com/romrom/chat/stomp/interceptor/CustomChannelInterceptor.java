package com.romrom.chat.stomp.interceptor;

import com.romrom.auth.dto.CustomUserDetails;
import com.romrom.auth.jwt.JwtUtil;
import com.romrom.chat.stomp.presence.ChatSessionPresenceRegistry;
import com.romrom.common.constant.AccountStatus;
import com.romrom.common.exception.CustomException;
import com.romrom.common.exception.ErrorCode;
import com.romrom.member.service.MemberService;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class CustomChannelInterceptor implements ChannelInterceptor {

  private static final String SUB_PREFIX = "/sub/";
  private static final String EXCHANGE_PREFIX = "/exchange/chat.exchange/";
  public static final String SESSION_USER_KEY = "user";

  private final JwtUtil jwtUtil;
  private final ChatSessionPresenceRegistry chatSessionPresenceRegistry;
  private final MemberService memberService;

  @Override
  public Message<?> preSend(Message<?> message, MessageChannel messageChannel) {
    /** StompHeaderAccessor는 일회성 객체
     * 따라서 CONNECT 에서 setUser()로 설정한 사용자 정보는 Principal 타입으로 저장됨
     * Principal 타입은 getName()밖에 못쓰므로 토큰 만료 검증 불가능
     * 그래서 세션에 사용자 정보를 저장해두고, SUBSCRIBE, SEND 등에서 세션을 통해 사용자 정보를 조회하도록 구현
     * 그 원리는 StompHeaderAccessor.getSessionAttributes()가 HttpSession이 아닌, WebSocket 세션을 반환하기 때문
     * WebSocket 세션은 CONNECT 시점부터 유지되므로, 세션에 저장한 사용자 정보도 계속 조회 가능
    */
    StompHeaderAccessor accessor = StompHeaderAccessor.wrap(message);
    StompCommand command = accessor.getCommand();
    if (command == null) {
      return message;
    }

    log.debug("{} 요청 - 현재 목적지 주소: {}", command, accessor.getDestination());
    switch (command) {
      case CONNECT -> { // STOMP 연결 요청
        return handleConnect(message, accessor);
      }
      case SUBSCRIBE -> { // STOMP 구독 요청
        validatePrincipalExpiration(accessor);
        chatSessionPresenceRegistry.registerSubscription(
            accessor.getSessionId(), accessor.getSubscriptionId(), accessor.getDestination());
        return handleInboundSubscribe(message, accessor);
      }
      case UNSUBSCRIBE -> { // STOMP 구독 해제 (방 화면 이탈 시 읽음 채널 해제)
        chatSessionPresenceRegistry.removeSubscription(accessor.getSessionId(), accessor.getSubscriptionId());
        return message;
      }
      case SEND -> { // 클라이언트 -> 서버(브로커) 메시지 발행
        verifyNotSuspended(validatePrincipalExpiration(accessor));
        return message;
      }
      case MESSAGE -> { // 서버(브로커) -> 클라이언트 발행된 메시지
        return handleOutboundMessage(message, accessor);
      }
      default -> {
        return message;
      }
    }
  }

  /**
   * CONNECT 요청 핸들러
   */
  private Message<?> handleConnect(Message<?> message, StompHeaderAccessor accessor) {
    String bearerToken = accessor.getFirstNativeHeader("Authorization");
    if (bearerToken == null || !bearerToken.startsWith("Bearer ")) {
      log.warn("CONNECT 요청: Authorization 헤더가 없거나 형식이 잘못됨");
      throw new CustomException(ErrorCode.UNAUTHORIZED);
    }
    String token = bearerToken.substring(7);
    if (!jwtUtil.validateAccessToken(token)) {
      log.warn("토큰이 유효하지 않습니다.");
      throw new CustomException(ErrorCode.INVALID_ACCESS_TOKEN);
    }
    CustomUserDetails customUserDetails = (CustomUserDetails) jwtUtil.getAuthentication(token).getPrincipal();
    // 정지 회원 연결 거절 (REST 필터와 같은 기준, 앱은 ERROR 수신 > 토큰 재발급의 403 으로 정지 안내)
    if (customUserDetails.getMember().getAccountStatus() == AccountStatus.SUSPENDED_ACCOUNT) {
      log.warn("[stomp] rejected 403 : suspended member connect, memberId={}", customUserDetails.getMember().getMemberId());
      throw new CustomException(ErrorCode.SUSPENDED_MEMBER);
    }
    customUserDetails.confirmExpire(jwtUtil.getRemainingValidationMilliSecond(token));
    accessor.setUser(customUserDetails); // StompHeaderAccessor의 setUser()는 principal 타입 -> getName() 밖에 못함
    // 그러나 MessageMapping 에서 스프링이 user를 자동으로 넣어주므로 이 메서드는 꼭 필요함

    // 그래서 세션에 직접 사용자 정보를 저장
    Map<String, Object> sessionAttributes = accessor.getSessionAttributes();
    if (sessionAttributes == null) {
      // 세션 속성이 null이면 이후 SUBSCRIBE/SEND에서 사용자 정보를 조회할 수 없어 NPE가 발생한다.
      // 연결을 허용하지 말고 CONNECT 단계에서 즉시 인증 오류로 거부한다.
      log.error("세션 속성을 가져올 수 없습니다. CONNECT 요청을 거부합니다.");
      throw new CustomException(ErrorCode.UNAUTHORIZED);
    }
    sessionAttributes.put(SESSION_USER_KEY, customUserDetails); // "user"라는 키로 저장
    log.debug("세션에 사용자 정보 저장 완료: {}", customUserDetails.getMemberId());
    // 기기(세션)별 열람 방 추적 (#755)
    chatSessionPresenceRegistry.registerSession(accessor.getSessionId(), customUserDetails.getMember().getMemberId());

    log.debug("CONNECT 요청: 사용자 {} 인증 완료", customUserDetails.getMemberId());
    return MessageBuilder.createMessage(message.getPayload(), accessor.getMessageHeaders());
  }

  /**
   * INBOUND 구독 핸들러 (Subscribe)
   * 클라이언트 -> 서버
   */
  private Message<?> handleInboundSubscribe(Message<?> message, StompHeaderAccessor accessor) {
    String destination = accessor.getDestination();
    log.debug("INBOUND SUBSCRIBE - 원래 구독 주소: {}", destination);
    if (destination != null && destination.startsWith(SUB_PREFIX)) {
      String convertedDestination = convertToExchangeDestination(destination);
      log.debug("INBOUND SUBSCRIBE - 변경된 구독 주소: {}", convertedDestination);
      accessor.setDestination(convertedDestination);
      return MessageBuilder.createMessage(message.getPayload(), accessor.getMessageHeaders());
    }
    return message;
  }

  /**
   * OUTBOUND 메시지 핸들러 (Message)
   * 서버(브로커) -> 클라이언트
   */
  private Message<?> handleOutboundMessage(Message<?> message, StompHeaderAccessor accessor) {
    String destination = accessor.getDestination();
    log.debug("OUTBOUND SUBSCRIBE - 원래 발행 주소: {}", destination);
    if (destination != null && destination.startsWith(EXCHANGE_PREFIX)) {
      String convertedDestination = convertToSubDestination(destination);
      log.debug("OUTBOUND SUBSCRIBE - 변경된 발행 주소: {}", convertedDestination);
      accessor.setDestination(convertedDestination);
      return MessageBuilder.createMessage(message.getPayload(), accessor.getMessageHeaders());
    }
    return message;
  }

  /**
   * 요청 Principal 만료 검증
   */
  private CustomUserDetails validatePrincipalExpiration(StompHeaderAccessor accessor) {
    // accessor.getUser() -> @Presend 메서드가 끝난 이후에 정보가 채워지기 떄문에, null이 반환됨
    // 따라서 세션으로 사용자 정보를 조회해야 함
    Map<String, Object> sessionAttributes = accessor.getSessionAttributes();
    if (sessionAttributes == null) {
      // CONNECT를 거치지 않았거나 세션 속성이 없는 비정상 요청 -> NPE 대신 인증 오류로 거부
      log.error("세션 속성을 가져올 수 없습니다. 인증된 사용자가 아닙니다.");
      throw new CustomException(ErrorCode.UNAUTHORIZED);
    }
    CustomUserDetails customUserDetails = (CustomUserDetails) sessionAttributes.get(SESSION_USER_KEY);
    if (customUserDetails == null) {
      log.error("세션에서 사용자 정보를 찾을 수 없습니다. 인증된 사용자가 아닙니다.");
      throw new CustomException(ErrorCode.UNAUTHORIZED);
    }
    customUserDetails.validateExpiration();
    return customUserDetails;
  }

  /**
   * 연결 뒤에 정지된 회원의 전송 거절 (세션의 회원 정보는 연결 시점 값이라 DB 상태를 다시 확인)
   */
  private void verifyNotSuspended(CustomUserDetails customUserDetails) {
    UUID memberId = customUserDetails.getMember().getMemberId();
    if (memberService.isSuspendedMember(memberId)) {
      log.warn("[stomp] rejected 403 : suspended member send, memberId={}", memberId);
      throw new CustomException(ErrorCode.SUSPENDED_MEMBER);
    }
  }

  private String convertToExchangeDestination(String destination) {
    return destination.replace(SUB_PREFIX, EXCHANGE_PREFIX);
  }

  private String convertToSubDestination(String destination) {
    return destination.replace(EXCHANGE_PREFIX, SUB_PREFIX);
  }
}
