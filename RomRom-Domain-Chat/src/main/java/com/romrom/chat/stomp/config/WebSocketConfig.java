package com.romrom.chat.stomp.config;

import com.romrom.chat.stomp.interceptor.CustomChannelInterceptor;
import com.romrom.chat.stomp.interceptor.StompDestinationAuthorizationInterceptor;
import com.romrom.chat.stomp.properties.StompRelayProperties;
import com.romrom.chat.stomp.properties.WebSocketProperties;
import com.romrom.common.websocket.DiagnosticHandshakeHandler;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

@Configuration
@RequiredArgsConstructor
@EnableWebSocketMessageBroker
@EnableConfigurationProperties({
    WebSocketProperties.class,
    StompRelayProperties.class
})
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

  private final WebSocketProperties webSocketProperties;
  private final StompRelayProperties stompRelayProperties;
  private final CustomChannelInterceptor customChannelInterceptor;
  private final StompDestinationAuthorizationInterceptor stompDestinationAuthorizationInterceptor;

  @Override
  public void configureMessageBroker(MessageBrokerRegistry registry) {

    // 클라이언트 -> 서버 메시지 전송 prefix
    registry.setApplicationDestinationPrefixes(webSocketProperties.getAppDestinationPrefix());

    // RabbitMQ STOMP 릴레이 설정
    registry.enableStompBrokerRelay(stompRelayProperties.getRelayDestinations().toArray(String[]::new))
        .setRelayHost(stompRelayProperties.getHost())
        .setRelayPort(stompRelayProperties.getPort())
        .setVirtualHost(stompRelayProperties.getVirtualHost())
        .setClientLogin(stompRelayProperties.getUsername())
        .setClientPasscode(stompRelayProperties.getPassword())
        .setSystemLogin(stompRelayProperties.getUsername())
        .setSystemPasscode(stompRelayProperties.getPassword());

    //registry.setPathMatcher(new AntPathMatcher("."));
    // .으로 구분하게되면 app/chat.send 인식 못해서 메시지 컨트롤러로 요청이 안들어가, SEND 불가능
    registry.setUserDestinationPrefix(webSocketProperties.getUserDestinationPrefix());
  }

  @Override
  public void registerStompEndpoints(StompEndpointRegistry registry) {
    // 웹소켓 연결을 위한 엔드포인트 등록: 순수 WebSocket 엔드포인트
    registry.addEndpoint(webSocketProperties.getEndpointPath())
        .setHandshakeHandler(new DiagnosticHandshakeHandler())
        .setAllowedOriginPatterns(webSocketProperties.getAllowedOrigins().toArray(String[]::new));
  }

  @Override
  public void configureClientInboundChannel(ChannelRegistration registration) {
    // 클라이언트 -> 서버 (CONNECT/SUBSCRIBE/SEND 등)
    // 권한 확인 먼저 (구독 상태 등록·주소 변환 전)
    registration.interceptors(stompDestinationAuthorizationInterceptor, customChannelInterceptor);
  }

  @Override
  public void configureClientOutboundChannel(ChannelRegistration registration) {
    // 서버(브로커) -> 클라이언트 (MESSAGE 등)
    registration.interceptors(customChannelInterceptor);
  }
}
