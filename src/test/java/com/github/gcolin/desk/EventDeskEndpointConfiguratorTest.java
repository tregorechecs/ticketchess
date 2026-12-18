package com.github.gcolin.desk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.github.gcolin.auth.ActiveLoggedUsers;
import com.github.gcolin.auth.AuthTokens;
import com.github.gcolin.platform.AppContext;
import com.github.gcolin.platform.Config;
import jakarta.servlet.http.HttpSession;
import jakarta.websocket.HandshakeResponse;
import jakarta.websocket.server.HandshakeRequest;
import jakarta.websocket.server.ServerEndpointConfig;
import java.lang.reflect.Field;
import java.net.URI;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class EventDeskEndpointConfiguratorTest {
    private static final String ORIGIN = "http://localhost:8080";

    @AfterEach
    void clearContext() throws Exception {
        var method = AppContext.class.getDeclaredMethod("clearTestInstance");
        method.setAccessible(true);
        method.invoke(null);
    }

    @Test
    void checkOriginAllowsConfiguredBaseUrl() throws Exception {
        Config config = config();
        EventDeskService service = mock(EventDeskService.class);
        when(service.isAllowedOrigin(ORIGIN)).thenReturn(true);
        when(service.isAllowedOrigin("https://evil.example")).thenReturn(false);
        install(config, service);
        EventDeskEndpointConfigurator configurator = new EventDeskEndpointConfigurator();
        assertTrue(configurator.checkOrigin(ORIGIN));
        assertFalse(configurator.checkOrigin("https://evil.example"));
    }

    @Test
    void handshakeAcceptsAuthorizedDeskTicketAndExtractsAllowedEvents() throws Exception {
        Config config = config();
        EventDeskService service = mock(EventDeskService.class);
        when(service.hasDeskAccess("desk@test")).thenReturn(true);
        when(service.canAccessEventFromOrigin(12, ORIGIN)).thenReturn(true);
        install(config, service);
        String ticket = AuthTokens.issue(
                "desk@test",
                "desk@test",
                AuthTokens.TYP_DESK,
                AuthTokens.DEFAULT_DESK_TTL_MS,
                Map.of("scope", AuthTokens.TYP_DESK, "eventIds", List.of(12, "13", "bad")),
                config.getKeys());
        HandshakeRequest request = request(URI.create("/ws/event/12/desk?ticket=" + ticket));
        when(request.getParameterMap()).thenReturn(Map.of("ticket", List.of(ticket)));
        when(request.getHeaders()).thenReturn(Map.of("Origin", List.of(ORIGIN)));
        ServerEndpointConfig sec = mock(ServerEndpointConfig.class);
        Map<String, Object> props = new java.util.HashMap<>();
        when(sec.getUserProperties()).thenReturn(props);
        new EventDeskEndpointConfigurator().modifyHandshake(sec, request, mock(HandshakeResponse.class));
        assertEquals("desk@test", props.get("email"));
        assertEquals(true, props.get("authorized"));
        assertEquals(List.of(12, 13), props.get("allowedEventIds"));
    }

    @Test
    void handshakeRejectsSessionOrMagicLoginAsDeskTicket() throws Exception {
        Config config = config();
        EventDeskService service = mock(EventDeskService.class);
        when(service.hasDeskAccess("user@test")).thenReturn(true);
        when(service.canAccessEventFromOrigin(12, ORIGIN)).thenReturn(true);
        install(config, service);

        String session = AuthTokens.issue(
                "user@test", "user@test", AuthTokens.TYP_SESSION, 60_000, Map.of(), config.getKeys());
        String magic = AuthTokens.issue(
                "user@test", "user@test", AuthTokens.TYP_MAGIC_LOGIN, 60_000, Map.of(), config.getKeys());

        for (String ticket : List.of(session, magic)) {
            HandshakeRequest request = request(URI.create("/ws/event/12/desk?ticket=" + ticket));
            when(request.getParameterMap()).thenReturn(Map.of("ticket", List.of(ticket)));
            when(request.getHeaders()).thenReturn(Map.of("Origin", List.of(ORIGIN)));
            ServerEndpointConfig sec = mock(ServerEndpointConfig.class);
            Map<String, Object> props = new java.util.HashMap<>();
            when(sec.getUserProperties()).thenReturn(props);
            new EventDeskEndpointConfigurator().modifyHandshake(sec, request, mock(HandshakeResponse.class));
            assertEquals(false, props.get("authorized"));
        }
    }

    @Test
    void handshakeFallsBackToHttpSessionAndRejectsInvalidTicketOrEvent() throws Exception {
        Config config = config();
        EventDeskService service = mock(EventDeskService.class);
        when(service.hasDeskAccess("session@test")).thenReturn(true);
        when(service.canAccessEventFromOrigin(99, ORIGIN)).thenReturn(true);
        when(service.collectionEventIds(99)).thenReturn(List.of(99));
        install(config, service);
        HttpSession session = mock(HttpSession.class);
        when(session.getAttribute("auth.email")).thenReturn("session@test");
        HandshakeRequest request = request(URI.create("/ws/event/99/desk?ticket=invalid"));
        when(request.getHttpSession()).thenReturn(session);
        when(request.getParameterMap()).thenReturn(Map.of());
        when(request.getHeaders()).thenReturn(Map.of("Origin", List.of(ORIGIN)));
        ServerEndpointConfig sec = mock(ServerEndpointConfig.class);
        Map<String, Object> props = new java.util.HashMap<>();
        when(sec.getUserProperties()).thenReturn(props);
        new EventDeskEndpointConfigurator().modifyHandshake(sec, request, mock(HandshakeResponse.class));
        assertEquals("session@test", props.get("email"));
        assertEquals(true, props.get("authorized"));
        assertEquals(List.of(99), props.get("allowedEventIds"));

        when(session.getAttribute("auth.email")).thenReturn(null);
        props.clear();
        new EventDeskEndpointConfigurator().modifyHandshake(sec, request, mock(HandshakeResponse.class));
        assertEquals(false, props.get("authorized"));
    }

    @Test
    void handshakeRejectsWhenEventNotInOriginOrg() throws Exception {
        Config config = config();
        EventDeskService service = mock(EventDeskService.class);
        when(service.hasDeskAccess("session@test")).thenReturn(true);
        when(service.canAccessEventFromOrigin(99, ORIGIN)).thenReturn(false);
        install(config, service);
        HttpSession session = mock(HttpSession.class);
        when(session.getAttribute("auth.email")).thenReturn("session@test");
        HandshakeRequest request = request(URI.create("/ws/event/99/desk"));
        when(request.getHttpSession()).thenReturn(session);
        when(request.getParameterMap()).thenReturn(Map.of());
        when(request.getHeaders()).thenReturn(Map.of("Origin", List.of(ORIGIN)));
        ServerEndpointConfig sec = mock(ServerEndpointConfig.class);
        Map<String, Object> props = new java.util.HashMap<>();
        when(sec.getUserProperties()).thenReturn(props);
        new EventDeskEndpointConfigurator().modifyHandshake(sec, request, mock(HandshakeResponse.class));
        assertEquals(false, props.get("authorized"));
    }

    private static Config config() {
        Config config = new Config();
        config.getProperties().setProperty("testmode", "true");
        config.applyRuntime();
        return config;
    }

    private static void install(Config config, EventDeskService service) throws Exception {
        var method = AppContext.class.getDeclaredMethod("initForTest", ActiveLoggedUsers.class);
        method.setAccessible(true);
        method.invoke(null, mock(ActiveLoggedUsers.class));
        AppContext context = AppContext.get();
        set(context, "config", config);
        set(context, "eventDeskService", service);
    }

    private static HandshakeRequest request(URI uri) {
        HandshakeRequest request = mock(HandshakeRequest.class);
        when(request.getRequestURI()).thenReturn(uri);
        when(request.getHeaders()).thenReturn(Map.of());
        return request;
    }

    private static void set(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
