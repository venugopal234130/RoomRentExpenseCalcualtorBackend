package com.example.otp.websocket;

import com.example.otp.service.JwtService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.websocket.CloseReason;
import jakarta.websocket.OnClose;
import jakarta.websocket.OnError;
import jakarta.websocket.OnOpen;
import jakarta.websocket.Session;
import jakarta.websocket.server.ServerEndpoint;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@ServerEndpoint("/ws/notifications")
public class NotificationWebSocketEndpoint {
    private static final Logger log = LoggerFactory.getLogger(NotificationWebSocketEndpoint.class);
    private static final Map<String, Set<Session>> SESSIONS = new ConcurrentHashMap<>();
    private static final Map<String, String> SESSION_TO_PHONE = new ConcurrentHashMap<>();

    private static volatile JwtService jwtService;
    private static volatile ObjectMapper objectMapper;

    public static void configure(JwtService jwt, ObjectMapper mapper) {
        jwtService = jwt;
        objectMapper = mapper;
    }

    @OnOpen
    public void onOpen(Session session) {
        List<String> tokens = session.getRequestParameterMap().get("token");
        String token = (tokens == null || tokens.isEmpty()) ? null : tokens.get(0);
        if (token == null || token.isBlank() || jwtService == null) {
            closeQuietly(session, CloseReason.CloseCodes.VIOLATED_POLICY, "Missing token");
            return;
        }
        try {
            String phone = jwtService.parseSubject(token);
            if (phone == null || phone.isBlank()) {
                closeQuietly(session, CloseReason.CloseCodes.VIOLATED_POLICY, "Invalid token");
                return;
            }
            SESSION_TO_PHONE.put(session.getId(), phone);
            SESSIONS.computeIfAbsent(phone, k -> ConcurrentHashMap.newKeySet()).add(session);
            log.info("WebSocket connected for {} (active sessions: {})", phone, SESSIONS.get(phone).size());
        } catch (Exception ex) {
            closeQuietly(session, CloseReason.CloseCodes.VIOLATED_POLICY, "Unauthorized");
        }
    }

    @OnClose
    public void onClose(Session session) {
        removeSession(session);
    }

    @OnError
    public void onError(Session session, Throwable error) {
        log.debug("WebSocket error for session {}: {}", session.getId(), error.getMessage());
        removeSession(session);
    }

    public static int sendToPhone(String phoneNumber, Map<String, Object> payload) {
        if (objectMapper == null) return 0;
        Set<Session> sessions = SESSIONS.get(phoneNumber);
        if (sessions == null || sessions.isEmpty()) {
            return 0;
        }
        String json;
        try {
            json = objectMapper.writeValueAsString(payload);
        } catch (Exception ex) {
            log.error("Failed to serialize WebSocket notification: {}", ex.getMessage());
            return 0;
        }
        int delivered = 0;
        for (Session session : List.copyOf(sessions)) {
            if (!session.isOpen()) {
                removeSession(session);
                continue;
            }
            try {
                synchronized (session) {
                    session.getBasicRemote().sendText(json);
                }
                delivered++;
            } catch (IOException ex) {
                log.debug("Failed sending WebSocket push to {}: {}", phoneNumber, ex.getMessage());
                removeSession(session);
            }
        }
        return delivered;
    }

    public static boolean isConnected(String phoneNumber) {
        Set<Session> sessions = SESSIONS.get(phoneNumber);
        return sessions != null && sessions.stream().anyMatch(Session::isOpen);
    }

    private static void removeSession(Session session) {
        String phone = SESSION_TO_PHONE.remove(session.getId());
        if (phone != null) {
            Set<Session> set = SESSIONS.get(phone);
            if (set != null) {
                set.remove(session);
                if (set.isEmpty()) {
                    SESSIONS.remove(phone, set);
                }
            }
        }
    }

    private static void closeQuietly(Session session, CloseReason.CloseCodes code, String reason) {
        try {
            session.close(new CloseReason(code, reason));
        } catch (IOException ignored) {
        }
    }
}
