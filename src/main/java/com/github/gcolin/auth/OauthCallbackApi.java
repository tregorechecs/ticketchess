package com.github.gcolin.auth;

import com.github.gcolin.platform.Caches;
import com.github.gcolin.platform.Redirects;
import com.github.gcolin.platform.RequestContext;
import com.github.gcolin.platform.AppContext;
import com.github.gcolin.platform.Config;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Path("/{callback: oauth-callback|keycloak-callback}")
public class OauthCallbackApi {

    private static final Logger logger = LoggerFactory.getLogger(OauthCallbackApi.class);
    private static final OidcIdTokenVerifier SHARED_ID_TOKEN_VERIFIER = new OidcIdTokenVerifier();

    protected OidcIdTokenVerifier idTokenVerifier() {
        return SHARED_ID_TOKEN_VERIFIER;
    }

    protected HttpResponse<String> requestToken(String form) throws IOException, InterruptedException {
        String tokenUrl = AppContext.get().config().getOauthTokenUrl();
        if (tokenUrl == null || tokenUrl.isBlank()) {
            throw new IOException("OAuth token URL is not configured");
        }
        HttpRequest tokenRequest = HttpRequest.newBuilder()
                .uri(URI.create(tokenUrl))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form))
                .build();
        return HttpClient.newHttpClient().send(tokenRequest, HttpResponse.BodyHandlers.ofString());
    }

    protected HttpResponse<String> requestUserinfo(String accessToken) throws IOException, InterruptedException {
        String userinfoUrl = AppContext.get().config().getOauthUserinfoUrl();
        if (userinfoUrl == null || userinfoUrl.isBlank()) {
            throw new IOException("OAuth userinfo URL is not configured");
        }
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(userinfoUrl))
                .header("Authorization", "Bearer " + accessToken)
                .GET()
                .build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }

    @GET
    public Response callback(@QueryParam("code") String code, @QueryParam("state") String state) {
        if (code == null || code.isBlank()) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity("Missing code")
                    .build();
        }

        String redirectPath = OauthStartApi.consumeState(RequestContext.require().request(), state);
        if (redirectPath == null) {
            return Response.status(Response.Status.FORBIDDEN)
                    .entity("Invalid or missing OAuth state")
                    .build();
        }

        String clientId = nullToEmpty(AppContext.get().config().getOauthClientId());
        String clientSecret = nullToEmpty(AppContext.get().config().getOauthClientSecret());
        String form = "grant_type=authorization_code"
                + "&code="
                + URLEncoder.encode(code, StandardCharsets.UTF_8)
                + "&client_id="
                + URLEncoder.encode(clientId, StandardCharsets.UTF_8)
                + "&client_secret="
                + URLEncoder.encode(clientSecret, StandardCharsets.UTF_8)
                + "&redirect_uri="
                + URLEncoder.encode(AppContext.get().config().getOauthRedirectUri(), StandardCharsets.UTF_8);

        try {
            HttpResponse<String> tokenResponse = requestToken(form);
            if (tokenResponse.statusCode() != 200) {
                return Response.status(Response.Status.UNAUTHORIZED)
                        .entity("Token exchange failed")
                        .build();
            }

            JSONObject json = new JSONObject(tokenResponse.body());
            JSONObject profile = profileFromTokenResponse(json);
            if (profile == null) {
                return Response.status(Response.Status.UNAUTHORIZED)
                        .entity("Unable to read user profile")
                        .build();
            }

            String username = profile.optString("preferred_username");
            if (!profile.isNull("name") && !profile.optString("name").isBlank()) {
                username = profile.optString("name");
            }
            if (username == null || username.isBlank()) {
                username = profile.optString("email");
            }
            String email = profile.optString("email");

            if (email == null || email.isBlank()) {
                return Response.status(Response.Status.UNAUTHORIZED)
                        .entity("Missing email in identity provider profile")
                        .build();
            }

            AuthCookies.rotateSessionIfPresent(RequestContext.require().request());

            RequestContext.require().loggedUser().setEmail(email);
            RequestContext.require().loggedUser().setUsername(username);
            RequestContext.require().loggedUser().setLogged(true);
            AppContext.get().caches().invalidateUser(email);

            String idToken = json.optString("id_token", null);
            if (idToken != null && !idToken.isBlank() && RequestContext.require().request() != null) {
                RequestContext.require().request().getSession(true).setAttribute(LogoutApi.SESSION_ID_TOKEN_ATTR, idToken);
            }
            String jwt = AuthTokens.issue(
                    email, username, AuthTokens.TYP_SESSION, AuthTokens.DEFAULT_SESSION_TTL_MS);

            URI redirectUri = Redirects.safeRedirect(
                    redirectPath,
                    RequestContext.require().uriInfo().getBaseUri(),
                    RequestContext.require().uriInfo());

            return Response.seeOther(redirectUri).cookie(AuthCookies.rememberMe(jwt)).build();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Response.serverError().entity("Token exchange interrupted").build();
        } catch (IOException e) {
            return Response.serverError()
                    .entity("I/O error during token exchange")
                    .build();
        }
    }

    private JSONObject profileFromTokenResponse(JSONObject json) throws IOException, InterruptedException {
        Config config = AppContext.get().config();
        String idToken = json.optString("id_token", null);
        if (idToken != null && !idToken.isBlank()) {
            try {
                Claims claims = idTokenVerifier()
                        .verify(
                                idToken,
                                config.getOauthJwksUrl(),
                                config.getOauthIssuer(),
                                config.getOauthClientId(),
                                null);
                return new JSONObject(claims);
            } catch (JwtException | IllegalArgumentException e) {
                logger.warn("Rejected OIDC id_token: {}", e.getMessage());
                return null;
            }
        }
        String accessToken = json.optString("access_token", null);
        if (accessToken != null && !accessToken.isBlank() && config.getOauthUserinfoUrl() != null) {
            HttpResponse<String> userinfo = requestUserinfo(accessToken);
            if (userinfo.statusCode() == 200) {
                JSONObject profile = new JSONObject(userinfo.body());
                if (profile.has("email_verified") && !profile.optBoolean("email_verified", true)) {
                    logger.warn("Rejected OAuth userinfo with email_verified=false");
                    return null;
                }
                return profile;
            }
        }
        return null;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
