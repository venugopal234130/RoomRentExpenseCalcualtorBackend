package com.example.otp.config;

import com.example.otp.service.JwtService;
import com.example.otp.websocket.NotificationWebSocketEndpoint;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.ServletContext;
import jakarta.websocket.DeploymentException;
import jakarta.websocket.server.ServerContainer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;

@Configuration
public class WebSocketConfig {
    private static final Logger log = LoggerFactory.getLogger(WebSocketConfig.class);

    private final ServletContext servletContext;
    private final JwtService jwtService;
    private final ObjectMapper objectMapper;

    public WebSocketConfig(ServletContext servletContext, JwtService jwtService, ObjectMapper objectMapper) {
        this.servletContext = servletContext;
        this.jwtService = jwtService;
        this.objectMapper = objectMapper;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void registerWebSocketEndpoints() {
        NotificationWebSocketEndpoint.configure(jwtService, objectMapper);
        Object attr = servletContext.getAttribute("jakarta.websocket.server.ServerContainer");
        if (attr instanceof ServerContainer container) {
            try {
                container.addEndpoint(NotificationWebSocketEndpoint.class);
                log.info("Registered WebSocket endpoint at /ws/notifications");
            } catch (DeploymentException ex) {
                log.error("Failed to register /ws/notifications WebSocket endpoint: {}", ex.getMessage());
            }
        } else {
            log.warn("ServerContainer not found; WebSocket endpoint /ws/notifications not registered");
        }
    }
}
