package com.github.gcolin.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.github.gcolin.platform.Caches;
import com.github.gcolin.platform.Config;
import com.github.gcolin.platform.RequestContext;
import com.github.gcolin.platform.TestContext;
import io.jsonwebtoken.Jwts;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.ws.rs.core.NewCookie;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriBuilder;
import jakarta.ws.rs.core.UriInfo;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.Map;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.Test;

class LoginApiTest {

    @Test
    void shouldRejectExternalRedirectUri() throws Exception {
        LoginApi api = new LoginApi();
        Config config = mock(Config.class);
        LoggedUser loggedUser = new LoggedUser();
        Caches caches = new Caches();
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpSession session = mock(HttpSession.class);
        UriInfo uriInfo = mock(UriInfo.class);

        SecretKey key = testKey();
        String jwt = AuthTokens.issue(
                "user@test.com", "User", AuthTokens.TYP_MAGIC_LOGIN, 60_000, Map.of(), key);

        when(config.getKeys()).thenReturn(key);
        when(config.getAdmins()).thenReturn(java.util.Set.of());
        when(request.getSession(false)).thenReturn(session);
        when(request.getSession(true)).thenReturn(session);
        when(uriInfo.getBaseUri()).thenReturn(URI.create("http://localhost:8080/"));
        when(uriInfo.getBaseUriBuilder()).thenReturn(UriBuilder.fromUri("http://localhost:8080/"));

        try (TestContext tc = TestContext.open(app -> {
            app.setConfig(config);
            app.setCaches(caches);
        }, ctx -> {
            ctx.setLoggedUser(loggedUser);
        })) {
            RequestContext.require().setRequest(request);
            RequestContext.require().setUriInfo(uriInfo);

            Response response = api.loginByMail(jwt, "https://evil.example/phish");

            assertEquals(303, response.getStatus());
            assertEquals(URI.create("http://localhost:8080/"), response.getLocation());
            verify(request).changeSessionId();
            NewCookie cookie = response.getCookies().get("remember_me");
            assertNotNull(cookie);
            assertNotNull(AuthTokens.parse(cookie.getValue(), AuthTokens.TYP_SESSION, key));
        }
    }

    @Test
    void shouldRejectDeskTicketAndSessionToken() throws Exception {
        LoginApi api = new LoginApi();
        Config config = mock(Config.class);
        SecretKey key = testKey();
        when(config.getKeys()).thenReturn(key);

        String deskTicket = AuthTokens.issue(
                "arb@test.com",
                "arb@test.com",
                AuthTokens.TYP_DESK,
                60_000,
                Map.of("scope", AuthTokens.TYP_DESK, "eventId", 1, "eventIds", List.of(1)),
                key);
        String sessionToken = AuthTokens.issue(
                "user@test.com", "User", AuthTokens.TYP_SESSION, 60_000, Map.of(), key);

        try (TestContext tc = TestContext.open(app -> {
            app.setConfig(config);
            app.setCaches(new Caches());
        }, ctx -> ctx.setLoggedUser(new LoggedUser()))) {
            assertEquals(401, api.loginByMail(deskTicket, "/").getStatus());
            assertEquals(401, api.loginByMail(sessionToken, "/").getStatus());
        }
    }

    @Test
    void shouldAcceptMagicLoginAndLegacyTokenWithoutTyp() throws Exception {
        LoginApi api = new LoginApi();
        Config config = mock(Config.class);
        LoggedUser loggedUser = new LoggedUser();
        Caches caches = new Caches();
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpSession session = mock(HttpSession.class);
        UriInfo uriInfo = mock(UriInfo.class);
        SecretKey key = testKey();

        when(config.getKeys()).thenReturn(key);
        when(config.getAdmins()).thenReturn(java.util.Set.of());
        when(request.getSession(false)).thenReturn(null);
        when(request.getSession(true)).thenReturn(session);
        when(uriInfo.getBaseUri()).thenReturn(URI.create("http://localhost:8080/"));
        when(uriInfo.getBaseUriBuilder()).thenReturn(UriBuilder.fromUri("http://localhost:8080/"));

        String magic = AuthTokens.issue(
                "user@test.com", "User", AuthTokens.TYP_MAGIC_LOGIN, 60_000, Map.of(), key);
        // Legacy: issued before LEGACY_CUTOFF, no typ/scope.
        String legacy = Jwts.builder()
                .subject("legacy@test.com")
                .issuer("Legacy")
                .issuedAt(Date.from(AuthTokens.LEGACY_CUTOFF.minusSeconds(3600)))
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(key, Config.JWT_ALGORITHM)
                .compact();

        try (TestContext tc = TestContext.open(app -> {
            app.setConfig(config);
            app.setCaches(caches);
        }, ctx -> ctx.setLoggedUser(loggedUser))) {
            RequestContext.require().setRequest(request);
            RequestContext.require().setUriInfo(uriInfo);

            assertEquals(303, api.loginByMail(magic, "/event/my").getStatus());
            assertEquals("user@test.com", loggedUser.getEmail());

            loggedUser.setEmail(null);
            loggedUser.setLogged(false);
            assertEquals(303, api.loginByMail(legacy, "/").getStatus());
            assertEquals("legacy@test.com", loggedUser.getEmail());
        }
    }

    private static SecretKey testKey() {
        return io.jsonwebtoken.security.Keys.hmacShaKeyFor(
                "01234567890123456789012345678901234567890123456789012".getBytes(StandardCharsets.UTF_8));
    }
}
