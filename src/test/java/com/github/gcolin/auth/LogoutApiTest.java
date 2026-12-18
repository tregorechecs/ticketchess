package com.github.gcolin.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.github.gcolin.platform.Config;
import com.github.gcolin.platform.RequestContext;
import com.github.gcolin.platform.TestContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class LogoutApiTest {

    @Test
    void logoutShouldInvalidateSessionAndRedirect() throws Exception {
        LogoutApi api = new LogoutApi();

        HttpSession session = mock(HttpSession.class);
        HttpServletRequest request = mock(HttpServletRequest.class);
        LoggedUser loggedUser = mock(LoggedUser.class);
        Config config = mock(Config.class);
        ActiveLoggedUsers activeLoggedUsers = mock(ActiveLoggedUsers.class);
        UriInfo uriInfo = mock(UriInfo.class);

        when(request.getSession(false)).thenReturn(session);
        when(session.getId()).thenReturn("session-id-123");
        when(loggedUser.getClaims()).thenReturn(null);
        when(config.getOauthLogoutUrl()).thenReturn(null);
        when(uriInfo.getBaseUri()).thenReturn(URI.create("http://localhost:8080"));

        try (TestContext tc = TestContext.open(app -> {
            app.setConfig(config);
            app.setActiveLoggedUsers(activeLoggedUsers);
        }, ctx -> {
            ctx.setLoggedUser(loggedUser);
        })) {
            RequestContext.require().setRequest(request);
            RequestContext.require().setUriInfo(uriInfo);

            Response response = api.logout();

            assertEquals(303, response.getStatus());
            verify(session).invalidate();
            verify(activeLoggedUsers).remove("session-id-123");
            assertNotNull(response.getCookies().get("remember_me"));
        }
    }

    @Test
    void logoutShouldHandleNullSession() throws Exception {
        LogoutApi api = new LogoutApi();

        HttpServletRequest request = mock(HttpServletRequest.class);
        LoggedUser loggedUser = mock(LoggedUser.class);
        Config config = mock(Config.class);
        UriInfo uriInfo = mock(UriInfo.class);

        when(request.getSession(false)).thenReturn(null);
        when(loggedUser.getClaims()).thenReturn(null);
        when(config.getOauthLogoutUrl()).thenReturn(null);
        when(uriInfo.getBaseUri()).thenReturn(URI.create("http://localhost:8080"));

        try (TestContext tc = TestContext.open(app -> {
            app.setConfig(config);
            app.setActiveLoggedUsers(mock(ActiveLoggedUsers.class));
        }, ctx -> {
            ctx.setLoggedUser(loggedUser);
        })) {
            RequestContext.require().setRequest(request);
            RequestContext.require().setUriInfo(uriInfo);

            Response response = api.logout();

            assertEquals(303, response.getStatus());
        }
    }

    @Test
    void logoutShouldRedirectToIdpWithoutIdToken() throws Exception {
        LogoutApi api = new LogoutApi();

        HttpServletRequest request = mock(HttpServletRequest.class);
        LoggedUser loggedUser = mock(LoggedUser.class);
        Config config = mock(Config.class);
        UriInfo uriInfo = mock(UriInfo.class);

        when(request.getSession(false)).thenReturn(null);
        when(loggedUser.getClaims()).thenReturn(null);
        when(config.getOauthLogoutUrl()).thenReturn("https://oauth2.example.org/oauth/logout");
        when(config.getPublicBaseUrl()).thenReturn("https://app.example.org");

        try (TestContext tc = TestContext.open(app -> {
            app.setConfig(config);
            app.setActiveLoggedUsers(mock(ActiveLoggedUsers.class));
        }, ctx -> {
            ctx.setLoggedUser(loggedUser);
        })) {
            RequestContext.require().setRequest(request);
            RequestContext.require().setUriInfo(uriInfo);

            Response response = api.logout();

            assertEquals(303, response.getStatus());
            String location = response.getLocation().toString();
            assertTrue(location.startsWith("https://oauth2.example.org/oauth/logout?"));
            assertTrue(location.contains("post_logout_redirect_uri="
                    + URLEncoder.encode("https://app.example.org", StandardCharsets.UTF_8)));
            assertTrue(!location.contains("id_token_hint="));
        }
    }

    @Test
    void logoutShouldIncludeIdTokenHintWhenPresent() throws Exception {
        LogoutApi api = new LogoutApi();

        HttpSession session = mock(HttpSession.class);
        HttpServletRequest request = mock(HttpServletRequest.class);
        LoggedUser loggedUser = mock(LoggedUser.class);
        Config config = mock(Config.class);
        ActiveLoggedUsers activeLoggedUsers = mock(ActiveLoggedUsers.class);
        UriInfo uriInfo = mock(UriInfo.class);

        when(request.getSession(false)).thenReturn(session);
        when(session.getId()).thenReturn("session-id-456");
        when(session.getAttribute(LogoutApi.SESSION_ID_TOKEN_ATTR))
                .thenReturn("eyJhbGciOiJSUzI1NiJ9.payload.sig");
        when(config.getOauthLogoutUrl()).thenReturn("https://oauth2.example.org/oauth/logout");
        when(config.getPublicBaseUrl()).thenReturn("https://app.example.org");

        try (TestContext tc = TestContext.open(app -> {
            app.setConfig(config);
            app.setActiveLoggedUsers(activeLoggedUsers);
        }, ctx -> {
            ctx.setLoggedUser(loggedUser);
        })) {
            RequestContext.require().setRequest(request);
            RequestContext.require().setUriInfo(uriInfo);

            Response response = api.logout();

            assertEquals(303, response.getStatus());
            verify(session).invalidate();
            verify(activeLoggedUsers).remove("session-id-456");
            String location = response.getLocation().toString();
            assertTrue(location.contains("id_token_hint="
                    + URLEncoder.encode("eyJhbGciOiJSUzI1NiJ9.payload.sig", StandardCharsets.UTF_8)));
        }
    }
}
