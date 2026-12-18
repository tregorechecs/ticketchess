package com.github.gcolin.auth;

import com.github.gcolin.platform.AppContext;
import com.github.gcolin.platform.Config;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.core.NewCookie;

/** Shared helpers for remember_me cookies and session fixation protection. */
public final class AuthCookies {

    public static final String REMEMBER_ME = "remember_me";
    private static final int REMEMBER_ME_MAX_AGE_SECONDS = 60 * 60 * 24 * 30;

    private AuthCookies() {}

    public static NewCookie rememberMe(String jwtValue) {
        boolean secure = shouldSecureCookies();
        return new NewCookie.Builder(REMEMBER_ME)
                .value(jwtValue)
                .path("/")
                .maxAge(REMEMBER_ME_MAX_AGE_SECONDS)
                .httpOnly(true)
                .secure(secure)
                .sameSite(NewCookie.SameSite.LAX)
                .build();
    }

    /** Clears the remember_me cookie (logout). */
    public static NewCookie clearRememberMe() {
        boolean secure = shouldSecureCookies();
        return new NewCookie.Builder(REMEMBER_ME)
                .value("")
                .path("/")
                .maxAge(0)
                .httpOnly(true)
                .secure(secure)
                .sameSite(NewCookie.SameSite.LAX)
                .build();
    }

    public static void rotateSessionIfPresent(HttpServletRequest request) {
        if (request != null && request.getSession(false) != null) {
            request.changeSessionId();
        }
    }

    static boolean shouldSecureCookies() {
        Config config = AppContext.get().config();
        return !config.isTestMode() && !Config.isTestEnvironment();
    }
}
