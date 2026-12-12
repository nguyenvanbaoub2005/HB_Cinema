package com.baobeodev.identity_service.configuration;

import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

  @Override
  public void configureMessageBroker(MessageBrokerRegistry registry) {
    ThreadPoolTaskScheduler taskScheduler = new ThreadPoolTaskScheduler();
    taskScheduler.setPoolSize(1);
    taskScheduler.setThreadNamePrefix("ws-heartbeat-");
    taskScheduler.initialize();

    registry
        .enableSimpleBroker("/topic")
        .setHeartbeatValue(new long[] {25000, 25000})
        .setTaskScheduler(taskScheduler);
    registry.setApplicationDestinationPrefixes("/app");
  }

  @Override
  public void registerStompEndpoints(StompEndpointRegistry registry) {
    String[] allowedOrigins = {
      "http://localhost:3000",
      "https://hb-cinema-web.pages.dev",
      "https://*.hb-cinema-web.pages.dev",
      "https://fil.id.vn",
      "https://*.fil.id.vn"
    };

    // SockJS endpoint for browser clients behind Cloudflare + Traefik (/identity/ws)
    registry.addEndpoint("/ws").setAllowedOriginPatterns(allowedOrigins).withSockJS();

    // Native WebSocket endpoint for direct ws/wss clients (/identity/ws-native)
    registry.addEndpoint("/ws-native").setAllowedOriginPatterns(allowedOrigins);
  }
}
