package com.github.gcolin.auth;

import com.github.gcolin.platform.RequestContext;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.github.gcolin.platform.MustacheHtml;
import com.github.gcolin.platform.TestContext;
import com.github.gcolin.platform.Config;
import com.github.gcolin.platform.Caches;
import io.jsonwebtoken.security.Keys;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriBuilder;
import jakarta.ws.rs.core.UriInfo;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AuthSimTest {

    @Test
    void doGetShouldRejectWhenOauthClientConfigured() throws Exception {
        AuthSim api = new AuthSim();
        Config config = mock(Config.class);
        when(config.isOauthEnabled()).thenReturn(true);

        try (TestContext tc = TestContext.openApp(app -> {
            app.setConfig(config);
        })) {

            assertThrows(WebApplicationException.class, () -> api.doGet(null));
        }
    }

    @Test
    void doGetShouldRejectWhenNotInTestMode() throws Exception {
        AuthSim api = new AuthSim();
        Config config = mock(Config.class);
        when(config.isOauthEnabled()).thenReturn(false);
        when(config.isAuthSimEnabled()).thenReturn(false);

        try (TestContext tc = TestContext.openApp(app -> {
            app.setConfig(config);
        })) {

            assertThrows(WebApplicationException.class, () -> api.doGet(null));
        }
    }

    @Test
    void doGetShouldReturnUserPicker() throws Exception {
        AuthSim api = new AuthSim();
        Config config = mock(Config.class);
        when(config.isOauthEnabled()).thenReturn(false);
        when(config.isAuthSimEnabled()).thenReturn(true);

        AuthSimUsers simUsers = new AuthSimUsers();
        simUsers.add(new AuthSimUsers.SimUser("admin@sim.local", "Admin", RoleCode.ADMIN));
        simUsers.add(new AuthSimUsers.SimUser("tresorier@sim.local", "Tresorier", RoleCode.TRESORIER));

        try (TestContext tc = TestContext.openApp(app -> {
            app.setConfig(config);
            app.setCaches(new Caches());
            app.setAuthSimUsers(simUsers);
        })) {
            String state = Base64.getUrlEncoder().encodeToString("event/my".getBytes(StandardCharsets.UTF_8));
            MustacheHtml html = api.doGet(state);

            assertEquals("auth/authsim.mustache", html.getTemplate());
            assertTrue((Boolean) html.getModel().get("hasUsers"));
            assertTrue((Boolean) html.getModel().get("hasAuthSimState"));
            assertEquals(state, html.getModel().get("authSimState"));
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> rows = (List<Map<String, Object>>) html.getModel().get("safeUsers");
            assertEquals(2, rows.size());
        }
    }

    @Test
    void loginAsShouldRedirectToDecodedState() throws Exception {
        AuthSim api = new AuthSim();
        Config config = mock(Config.class);
        when(config.isOauthEnabled()).thenReturn(false);
        when(config.isAuthSimEnabled()).thenReturn(true);
        when(config.getKeys()).thenReturn(Keys.hmacShaKeyFor("12345678901234567890123456789012".getBytes()));

        AuthSimUsers simUsers = new AuthSimUsers();
        simUsers.add(new AuthSimUsers.SimUser("admin@sim.local", "Admin", RoleCode.ADMIN));

        try (TestContext tc = TestContext.open(app -> {
            app.setConfig(config);
            app.setCaches(new Caches());
            app.setAuthSimUsers(simUsers);
        }, ctx -> {
            ctx.setLoggedUser(new LoggedUser());
        })) {
            RequestContext.require().setUriInfo(uriInfoTarget(URI.create("http://localhost:8080/event/my"), URI.create("http://localhost:8080/")));

            String state = Base64.getUrlEncoder().encodeToString("event/my".getBytes(StandardCharsets.UTF_8));
            Response response = api.loginAs("admin@sim.local", state);

            assertEquals(303, response.getStatus());
            assertEquals(URI.create("http://localhost:8080/event/my"), response.getLocation());
            assertNotNull(response.getCookies().get("remember_me"));
            assertEquals("admin@sim.local", RequestContext.require().loggedUser().getEmail());
        }
    }

    @Test
    void loginAsShouldRejectUnknownEmail() throws Exception {
        AuthSim api = new AuthSim();
        Config config = mock(Config.class);
        when(config.isOauthEnabled()).thenReturn(false);
        when(config.isAuthSimEnabled()).thenReturn(true);

        try (TestContext tc = TestContext.openApp(app -> {
            app.setConfig(config);
            app.setAuthSimUsers(new AuthSimUsers());
        })) {
            assertThrows(WebApplicationException.class, () -> api.loginAs("unknown@test.com", null));
        }
    }

    private static UriInfo uriInfoTarget(URI target, URI base) {
        UriInfo uriInfo = mock(UriInfo.class);
        UriBuilder builder = mock(UriBuilder.class);
        when(uriInfo.getBaseUriBuilder()).thenReturn(builder);
        when(uriInfo.getBaseUri()).thenReturn(base);
        when(builder.path("event/my")).thenReturn(builder);
        when(builder.build()).thenReturn(target);
        return uriInfo;
    }
}
