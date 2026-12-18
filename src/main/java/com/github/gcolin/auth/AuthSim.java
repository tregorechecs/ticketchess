package com.github.gcolin.auth;

import com.github.gcolin.platform.Config;
import com.github.gcolin.platform.MustacheHtml;
import com.github.gcolin.platform.RequestContext;
import com.github.gcolin.platform.AppContext;
import com.github.gcolin.platform.Transactional;
import io.jsonwebtoken.Jwts;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.NewCookie;
import jakarta.ws.rs.core.Response;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

@Path("auth-sim")
public class AuthSim {

    @GET
    @Path("logAs")
    @RequireRole(RoleCode.ADMIN)
    public Response logAs(@QueryParam("email") String email, @QueryParam("name") String name) {
        requireImpersonationAllowed();
        return completeLogin(email, name, null);
    }

    @GET
    @Path("as")
    public Response loginAs(@QueryParam("email") String email, @QueryParam("state") String state) {
        requireDevAuthSim();
        AuthSimUsers.SimUser user = AppContext.get()
                .authSimUsers()
                .findByEmail(email)
                .orElseThrow(() -> new WebApplicationException(Response.Status.BAD_REQUEST));
        return completeLogin(user.email(), user.name(), state);
    }

    @GET
    @Transactional
    public MustacheHtml doGet(@QueryParam("state") String state) {
        requireDevAuthSim();

        AuthSimUsers registry = AppContext.get().authSimUsers();
        if (registry.isEmpty()) {
            registry.ensureSeeded(
                    AppContext.get().config(),
                    RequestContext.require().userAuthorizationDao(),
                    AppContext.get().caches());
        }

        Map<String, Object> model = new HashMap<>();
        AuthMustacheView.enrichAuthSim(model, registry.list(), state);
        return new MustacheHtml(model, "auth/authsim.mustache");
    }

    private Response completeLogin(String email, String name, String state) {
        RequestContext.require().loggedUser().setEmail(email);
        RequestContext.require().loggedUser().setUsername(name);
        RequestContext.require().loggedUser().setLogged(true);
        AppContext.get().caches().getDebtCache().invalidateAll();
        AppContext.get().caches().getRoleCache().invalidateAll();
        rememberAuthInSession(email);

        String jwt = Jwts.builder()
                .subject(email)
                .issuer(name)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 1000L * 60 * 60 * 24 * 30))
                .signWith(AppContext.get().config().getKeys(), Config.JWT_ALGORITHM)
                .compact();

        NewCookie newCookie = new NewCookie.Builder("remember_me")
                .httpOnly(true)
                .maxAge(60 * 60 * 24 * 30)
                .path("/")
                .value(jwt)
                .build();

        if (state != null && !state.isBlank()) {
            try {
                String decodedState = new String(Base64.getUrlDecoder().decode(state), StandardCharsets.UTF_8);
                return Response.seeOther(
                                RequestContext.require().uriInfo().getBaseUriBuilder().path(decodedState).build())
                        .cookie(newCookie)
                        .build();
            } catch (IllegalArgumentException ignored) {
                // Invalid state → fall through to site root
            }
        }
        return Response.seeOther(RequestContext.require().uriInfo().getBaseUri()).cookie(newCookie).build();
    }

    private void rememberAuthInSession(String email) {
        HttpServletRequest request = RequestContext.require().request();
        if (request != null) {
            request.getSession(true).setAttribute("auth.email", email);
        }
    }

    private void requireDevAuthSim() {
        if (AppContext.get().config().isOauthEnabled() || !AppContext.get().config().isAuthSimEnabled()) {
            throw new WebApplicationException(Response.Status.FORBIDDEN);
        }
    }

    private void requireImpersonationAllowed() {
        if (!AppContext.get().config().isOauthEnabled() && !AppContext.get().config().isTestMode()) {
            throw new WebApplicationException(Response.Status.FORBIDDEN);
        }
    }
}
