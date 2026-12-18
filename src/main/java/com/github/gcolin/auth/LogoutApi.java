package com.github.gcolin.auth;

import com.github.gcolin.platform.RequestContext;
import com.github.gcolin.platform.AppContext;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.NewCookie;
import jakarta.ws.rs.core.Response;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

@Path("logout")
public class LogoutApi {

    public static final String SESSION_ID_TOKEN_ATTR = "auth.idToken";

    @GET
    public Response logout() {
        String idToken = null;
        var session = RequestContext.require().request().getSession(false);
        if (session != null) {
            Object stored = session.getAttribute(SESSION_ID_TOKEN_ATTR);
            if (stored instanceof String s && !s.isBlank()) {
                idToken = s;
            }
            AppContext.get().activeLoggedUsers().remove(session.getId());
            session.invalidate();
        }

        NewCookie cookie = AuthCookies.clearRememberMe();

        String logoutUrl = AppContext.get().config().getOauthLogoutUrl();
        if (logoutUrl != null && !logoutUrl.isBlank()) {
            StringBuilder target = new StringBuilder(logoutUrl);
            target.append("?post_logout_redirect_uri=")
                    .append(URLEncoder.encode(
                            AppContext.get().config().getPublicBaseUrl(), StandardCharsets.UTF_8));
            if (idToken != null && !idToken.isBlank()) {
                target.append("&id_token_hint=")
                        .append(URLEncoder.encode(idToken, StandardCharsets.UTF_8));
            }
            return Response.seeOther(URI.create(target.toString())).cookie(cookie).build();
        }
        return Response.seeOther(RequestContext.require().uriInfo().getBaseUri()).cookie(cookie).build();
    }
}
