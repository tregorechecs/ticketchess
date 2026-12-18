package com.github.gcolin.auth;

import com.github.gcolin.platform.MustacheHtml;
import com.github.gcolin.platform.RequestContext;
import com.github.gcolin.platform.AppContext;
import com.github.gcolin.platform.Transactional;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.NewCookie;
import jakarta.ws.rs.core.Response;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

@Path("auth-sim")
public class AuthSim {

    @POST
    @Path("logAs")
    @RequireRole(value = RoleCode.ADMIN, platformOnly = true)
    public Response logAs(@FormParam("email") String email, @FormParam("name") String name) {
        requireImpersonationAllowed();
        return completeLogin(email, name, null);
    }

    @POST
    @Path("as")
    public Response loginAs(@FormParam("email") String email, @FormParam("state") String state) {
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
        HttpServletRequest request = RequestContext.require().request();
        AuthCookies.rotateSessionIfPresent(request);
        RequestContext.require().loggedUser().setEmail(email);
        RequestContext.require().loggedUser().setUsername(name);
        RequestContext.require().loggedUser().setLogged(true);
        AppContext.get().caches().invalidateUser(email);
        if (request != null) {
            request.getSession(true).setAttribute("auth.email", email);
        }

        String jwt = AuthTokens.issue(email, name, AuthTokens.TYP_SESSION, AuthTokens.DEFAULT_SESSION_TTL_MS);
        NewCookie newCookie = AuthCookies.rememberMe(jwt);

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
