package com.github.gcolin.auth;

import com.github.gcolin.platform.RateLimit;
import com.github.gcolin.platform.RequestContext;
import com.github.gcolin.platform.AppContext;
import com.github.gcolin.platform.Redirects;
import io.jsonwebtoken.Claims;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Response;
import java.net.URI;

@Path("login")
public class LoginApi {

    @GET
    @RateLimit(maxAttempts = 3, windowSeconds = 60)
    public Response loginByMail(@QueryParam("jwt") String jwt, @QueryParam("redirect_uri") String redirectUri) {
        if (jwt == null || jwt.isBlank()) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity("Missing jwt query parameter")
                    .build();
        }

        Claims claims = AuthTokens.parse(jwt, AuthTokens.TYP_MAGIC_LOGIN);
        if (claims == null) {
            return Response.status(Response.Status.UNAUTHORIZED)
                    .entity("Invalid or expired token")
                    .build();
        }

        String email = claims.getSubject();
        if (email == null || email.isBlank()) {
            return Response.status(Response.Status.UNAUTHORIZED)
                    .entity("Invalid token payload")
                    .build();
        }

        HttpServletRequest request = RequestContext.require().request();
        AuthCookies.rotateSessionIfPresent(request);
        if (request != null) {
            request.getSession(true);
        }
        RequestContext.require().loggedUser().setEmail(email);
        RequestContext.require().loggedUser().setUsername(claims.getIssuer() == null || claims.getIssuer().isBlank() ? email : claims.getIssuer());
        RequestContext.require().loggedUser().setLogged(true);
        AppContext.get().caches().invalidateUser(email);

        String rememberJwt = AuthTokens.issue(
                email,
                RequestContext.require().loggedUser().getUsername(),
                AuthTokens.TYP_SESSION,
                AuthTokens.DEFAULT_SESSION_TTL_MS);

        URI redirectTo = Redirects.safeRedirect(redirectUri, RequestContext.require().uriInfo().getBaseUri(), RequestContext.require().uriInfo());

        return Response.seeOther(redirectTo).cookie(AuthCookies.rememberMe(rememberJwt)).build();
    }
}
