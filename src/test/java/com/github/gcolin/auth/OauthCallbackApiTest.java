package com.github.gcolin.auth;

import com.github.gcolin.platform.RequestContext;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.github.gcolin.platform.TestContext;
import com.github.gcolin.platform.Caches;
import com.github.gcolin.platform.Config;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriBuilder;
import jakarta.ws.rs.core.UriInfo;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;

class OauthCallbackApiTest {

    private static HttpServletRequest requestWithSession() {
        Map<String, Object> attrs = new HashMap<>();
        HttpSession session = mock(HttpSession.class);
        when(session.getAttribute(anyString())).thenAnswer(inv -> attrs.get(inv.getArgument(0)));
        doAnswer(inv -> {
            attrs.put(inv.getArgument(0), inv.getArgument(1));
            return null;
        }).when(session).setAttribute(anyString(), any());

        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getSession(false)).thenReturn(session);
        when(request.getSession(true)).thenReturn(session);
        when(request.getSession()).thenReturn(session);
        return request;
    }

    @Test
    void callbackShouldReturnBadRequestWhenCodeMissing() throws Exception {
        OauthCallbackApi api = new OauthCallbackApi() {};
        try (TestContext tc = TestContext.open(app -> {
            app.setCaches(new Caches());
            app.setConfig(mock(Config.class));
        }, ctx -> {
            ctx.setLoggedUser(mock(LoggedUser.class));
        })) {
            RequestContext.require().setUriInfo(mock(UriInfo.class));

            Response response = api.callback(null, null);

            assertEquals(400, response.getStatus());
        }
    }

    @Test
    void callbackShouldReturnForbiddenWhenStateMissingOrInvalid() throws Exception {
        OauthCallbackApi api = new OauthCallbackApi() {};
        HttpServletRequest request = requestWithSession();
        String validState = OauthStartApi.issueState(request.getSession(true), "/event/5");

        try (TestContext tc = TestContext.open(app -> {
            app.setCaches(new Caches());
            app.setConfig(mock(Config.class));
        }, ctx -> {
            ctx.setRequest(request);
            ctx.setLoggedUser(mock(LoggedUser.class));
        })) {
            assertEquals(403, api.callback("code", null).getStatus());
            assertEquals(403, api.callback("code", "").getStatus());
            assertEquals(403, api.callback("code", "forged-state").getStatus());
            assertNotEquals("forged-state", validState);
        }
    }

    @Test
    void callbackShouldHandleTokenExchangeFailure() throws Exception {
        @SuppressWarnings("unchecked")
        HttpResponse<String> response = mock(HttpResponse.class);
        OauthCallbackApi api = new OauthCallbackApi() {
            @Override
            protected HttpResponse<String> requestToken(String form) throws IOException, InterruptedException {
                return response;
            }
        };

        when(response.statusCode()).thenReturn(401);
        Config config = mock(Config.class);
        when(config.getOauthClientId()).thenReturn("id");
        when(config.getOauthClientSecret()).thenReturn("secret");
        when(config.getOauthRedirectUri()).thenReturn("http://localhost:8080/oauth-callback");

        HttpServletRequest request = requestWithSession();
        String state = OauthStartApi.issueState(request.getSession(true), "/");

        try (TestContext tc = TestContext.open(app -> {
            app.setCaches(new Caches());
            app.setConfig(config);
        }, ctx -> {
            ctx.setRequest(request);
            ctx.setLoggedUser(mock(LoggedUser.class));
        })) {
            RequestContext.require().setUriInfo(mock(UriInfo.class));

            Response r = api.callback("invalid_code", state);

            assertEquals(401, r.getStatus());
        }
    }

    @Test
    void callbackWithValidStateShouldRedirectRotateSessionAndPreventReplay() throws Exception {
        KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
        gen.initialize(2048);
        KeyPair kp = gen.generateKeyPair();
        String jwksJson = OidcIdTokenVerifierTest.toJwksJson("k1", (RSAPublicKey) kp.getPublic());
        OidcIdTokenVerifier verifier = new OidcIdTokenVerifier(url -> jwksJson);

        @SuppressWarnings("unchecked")
        HttpResponse<String> response = mock(HttpResponse.class);
        OauthCallbackApi api = new OauthCallbackApi() {
            @Override
            protected HttpResponse<String> requestToken(String form) throws IOException, InterruptedException {
                return response;
            }

            @Override
            protected OidcIdTokenVerifier idTokenVerifier() {
                return verifier;
            }
        };

        when(response.statusCode()).thenReturn(200);

        String idToken = Jwts.builder()
                .header()
                .keyId("k1")
                .and()
                .subject("u1")
                .issuer("https://sso.example.org")
                .audience()
                .add("id")
                .and()
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .claim("name", "test")
                .claim("email", "test@gmail.com")
                .claim("email_verified", true)
                .signWith(kp.getPrivate(), Jwts.SIG.RS256)
                .compact();
        JSONObject obj = new JSONObject();
        obj.put("id_token", idToken);
        when(response.body()).thenReturn(obj.toString());

        HttpServletRequest request = requestWithSession();
        String state = OauthStartApi.issueState(request.getSession(true), "/event/5");

        Config config = mock(Config.class);
        when(config.getAdmins()).thenReturn(Collections.emptySet());
        when(config.getOauthClientId()).thenReturn("id");
        when(config.getOauthClientSecret()).thenReturn("secret");
        when(config.getOauthRedirectUri()).thenReturn("http://localhost:8080/oauth-callback");
        when(config.getOauthJwksUrl()).thenReturn("https://sso.example.org/.well-known/jwks.json");
        when(config.getOauthIssuer()).thenReturn("https://sso.example.org");
        when(config.getKeys())
                .thenReturn(Keys.hmacShaKeyFor(
                        "9f3b2a8c5d4e7f1b2c9a0d6e3f1b4c7a8d2e5f9c1b0a3d6e4f7c8b9a2d1e6f3b"
                                .getBytes(StandardCharsets.UTF_8)));
        try (TestContext tc = TestContext.open(app -> {
            app.setCaches(new Caches());
            app.setConfig(config);
        }, ctx -> {
            ctx.setRequest(request);
            ctx.setLoggedUser(mock(LoggedUser.class));
        })) {
            UriInfo uriInfo = mock(UriInfo.class);
            UriBuilder uriBuilder = UriBuilder.fromUri("http://localhost:8080/");
            when(uriInfo.getBaseUri()).thenReturn(URI.create("http://localhost:8080/"));
            when(uriInfo.getBaseUriBuilder()).thenReturn(uriBuilder);
            RequestContext.require().setUriInfo(uriInfo);

            Response r = api.callback("valid_code", state);

            assertEquals(303, r.getStatus());
            assertEquals(URI.create("http://localhost:8080/event/5"), r.getLocation());
            verify(request).changeSessionId();

            // Replaying the same state must be rejected.
            assertEquals(403, api.callback("valid_code", state).getStatus());
        }
    }

    @Test
    void callbackShouldUseUserinfoWhenIdTokenMissing() throws Exception {
        @SuppressWarnings("unchecked")
        HttpResponse<String> tokenResponse = mock(HttpResponse.class);
        @SuppressWarnings("unchecked")
        HttpResponse<String> userinfoResponse = mock(HttpResponse.class);
        OauthCallbackApi api = new OauthCallbackApi() {
            @Override
            protected HttpResponse<String> requestToken(String form) {
                return tokenResponse;
            }

            @Override
            protected HttpResponse<String> requestUserinfo(String accessToken) {
                return userinfoResponse;
            }
        };

        when(tokenResponse.statusCode()).thenReturn(200);
        when(tokenResponse.body()).thenReturn(new JSONObject().put("access_token", "tok").toString());
        when(userinfoResponse.statusCode()).thenReturn(200);
        when(userinfoResponse.body())
                .thenReturn(new JSONObject().put("email", "user@example.com").put("name", "User").toString());

        HttpServletRequest request = requestWithSession();
        String state = OauthStartApi.issueState(request.getSession(true), "/");

        Config config = mock(Config.class);
        when(config.getAdmins()).thenReturn(Collections.emptySet());
        when(config.getOauthClientId()).thenReturn("id");
        when(config.getOauthClientSecret()).thenReturn("secret");
        when(config.getOauthRedirectUri()).thenReturn("http://localhost:8080/oauth-callback");
        when(config.getOauthUserinfoUrl()).thenReturn("https://example.com/userinfo");
        when(config.getKeys())
                .thenReturn(Keys.hmacShaKeyFor(
                        "9f3b2a8c5d4e7f1b2c9a0d6e3f1b4c7a8d2e5f9c1b0a3d6e4f7c8b9a2d1e6f3b"
                                .getBytes(StandardCharsets.UTF_8)));
        try (TestContext tc = TestContext.open(app -> {
            app.setCaches(new Caches());
            app.setConfig(config);
        }, ctx -> {
            ctx.setRequest(request);
            ctx.setLoggedUser(mock(LoggedUser.class));
        })) {
            UriInfo uriInfo = mock(UriInfo.class);
            UriBuilder uriBuilder = UriBuilder.fromUri("http://localhost:8080/");
            when(uriInfo.getBaseUri()).thenReturn(URI.create("http://localhost:8080/"));
            when(uriInfo.getBaseUriBuilder()).thenReturn(uriBuilder);
            RequestContext.require().setUriInfo(uriInfo);

            Response r = api.callback("code", state);

            assertEquals(303, r.getStatus());
            assertEquals(URI.create("http://localhost:8080/"), r.getLocation());
        }
    }

    @Test
    void callbackShouldRejectBlankEmail() throws Exception {
        @SuppressWarnings("unchecked")
        HttpResponse<String> tokenResponse = mock(HttpResponse.class);
        @SuppressWarnings("unchecked")
        HttpResponse<String> userinfoResponse = mock(HttpResponse.class);
        OauthCallbackApi api = new OauthCallbackApi() {
            @Override
            protected HttpResponse<String> requestToken(String form) {
                return tokenResponse;
            }

            @Override
            protected HttpResponse<String> requestUserinfo(String accessToken) {
                return userinfoResponse;
            }
        };

        when(tokenResponse.statusCode()).thenReturn(200);
        when(tokenResponse.body()).thenReturn(new JSONObject().put("access_token", "tok").toString());
        when(userinfoResponse.statusCode()).thenReturn(200);
        when(userinfoResponse.body()).thenReturn(new JSONObject().put("name", "No Email").toString());

        HttpServletRequest request = requestWithSession();
        String state = OauthStartApi.issueState(request.getSession(true), "/");

        Config config = mock(Config.class);
        when(config.getOauthClientId()).thenReturn("id");
        when(config.getOauthClientSecret()).thenReturn("secret");
        when(config.getOauthRedirectUri()).thenReturn("http://localhost:8080/oauth-callback");
        when(config.getOauthUserinfoUrl()).thenReturn("https://example.com/userinfo");
        when(config.isTestMode()).thenReturn(true);

        try (TestContext tc = TestContext.open(app -> {
            app.setCaches(new Caches());
            app.setConfig(config);
        }, ctx -> {
            ctx.setRequest(request);
            ctx.setLoggedUser(mock(LoggedUser.class));
        })) {
            assertEquals(401, api.callback("code", state).getStatus());
        }
    }

    @Test
    void startIssuesRandomStateAndSanitizesRedirect() {
        OauthStartApi startApi = new OauthStartApi();
        HttpServletRequest request = requestWithSession();
        Config config = mock(Config.class);
        when(config.isOauthEnabled()).thenReturn(true);
        when(config.getLoginUrl()).thenReturn("https://sso.example.org/oauth/authorize?client_id=c&state=");

        try (TestContext tc = TestContext.open(app -> app.setConfig(config), ctx -> ctx.setRequest(request))) {
            Response r = startApi.start(null, "https://evil.example/phish");
            assertEquals(303, r.getStatus());
            String location = r.getLocation().toString();
            assertTrue(location.startsWith("https://sso.example.org/oauth/authorize?client_id=c&state="));
            String issuedState = location.substring(location.indexOf("&state=") + "&state=".length());
            assertEquals("/", OauthStartApi.consumeState(request, issuedState));
        }
    }
}
