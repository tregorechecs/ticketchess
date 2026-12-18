package com.github.gcolin.auth;

import com.github.gcolin.platform.AppContext;
import com.github.gcolin.platform.Config;
import com.github.gcolin.platform.Redirects;
import com.github.gcolin.platform.RequestContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Response;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

@Path("oauth/start")
public class OauthStartApi {

    public static final String SESSION_STATES_ATTR = "oauth.pending.states";
    private static final int MAX_PENDING_STATES = 10;
    private static final SecureRandom RANDOM = new SecureRandom();

    @GET
    public Response start(@QueryParam("state") String encodedRedirect, @QueryParam("redirect_uri") String redirectUri) {
        Config config = AppContext.get().config();
        if (!config.isOauthEnabled()) {
            return Response.seeOther(URI.create(config.getLoginUrl() + (encodedRedirect == null ? "" : encodedRedirect)))
                    .build();
        }

        String safeRedirect = resolveRedirectPath(encodedRedirect, redirectUri);
        HttpSession session = RequestContext.require().request().getSession(true);
        String csrfState = issueState(session, safeRedirect);
        return Response.seeOther(URI.create(config.getLoginUrl() + csrfState)).build();
    }

    public static String issueState(HttpSession session, String redirectPath) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String state = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        String normalizedRedirect = normalizeRedirect(redirectPath);

        synchronized (session) {
            Map<String, String> states = getOrCreateStates(session);
            states.put(state, normalizedRedirect);
            while (states.size() > MAX_PENDING_STATES) {
                String oldest = states.keySet().iterator().next();
                states.remove(oldest);
            }
            session.setAttribute(SESSION_STATES_ATTR, states);
        }
        return state;
    }

    /**
     * Validates and consumes a one-time OAuth CSRF state from the session.
     *
     * @return the validated relative redirect path, or {@code null} if invalid/missing
     */
    public static String consumeState(HttpServletRequest request, String returnedState) {
        if (request == null || returnedState == null || returnedState.isBlank()) {
            return null;
        }
        HttpSession session = request.getSession(false);
        if (session == null) {
            return null;
        }
        byte[] candidateBytes = returnedState.getBytes(StandardCharsets.UTF_8);
        synchronized (session) {
            @SuppressWarnings("unchecked")
            Map<String, String> states = (Map<String, String>) session.getAttribute(SESSION_STATES_ATTR);
            if (states == null || states.isEmpty()) {
                return null;
            }
            String matchedKey = null;
            for (String key : states.keySet()) {
                if (MessageDigest.isEqual(key.getBytes(StandardCharsets.UTF_8), candidateBytes)) {
                    matchedKey = key;
                }
            }
            if (matchedKey == null) {
                return null;
            }
            String redirect = states.remove(matchedKey);
            session.setAttribute(SESSION_STATES_ATTR, states);
            return redirect == null ? "/" : redirect;
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> getOrCreateStates(HttpSession session) {
        Object existing = session.getAttribute(SESSION_STATES_ATTR);
        if (existing instanceof Map<?, ?> map) {
            return new LinkedHashMap<>((Map<String, String>) map);
        }
        return new LinkedHashMap<>();
    }

    static String resolveRedirectPath(String encodedRedirect, String redirectUri) {
        if (redirectUri != null && !redirectUri.isBlank()) {
            return normalizeRedirect(redirectUri);
        }
        if (encodedRedirect != null && !encodedRedirect.isBlank()) {
            try {
                String decoded = new String(Base64.getUrlDecoder().decode(encodedRedirect), StandardCharsets.UTF_8);
                return normalizeRedirect(decoded);
            } catch (IllegalArgumentException ignored) {
                return "/";
            }
        }
        return "/";
    }

    private static String normalizeRedirect(String path) {
        if (path == null || path.isBlank()) {
            return "/";
        }
        String trimmed = path.trim();
        if (!trimmed.startsWith("/")) {
            trimmed = "/" + trimmed;
        }
        return Redirects.isSafeRelativeRedirect(trimmed) ? trimmed : "/";
    }
}
