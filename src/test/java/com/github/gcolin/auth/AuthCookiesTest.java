package com.github.gcolin.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.github.gcolin.platform.AppContext;
import com.github.gcolin.platform.Config;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.ws.rs.core.NewCookie;
import java.lang.reflect.Field;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class AuthCookiesTest {

    @AfterEach
    void clearContext() throws Exception {
        var method = AppContext.class.getDeclaredMethod("clearTestInstance");
        method.setAccessible(true);
        method.invoke(null);
    }

    @Test
    void rememberMeUsesLaxAndInsecureInTestMode() throws Exception {
        Config config = mock(Config.class);
        when(config.isTestMode()).thenReturn(true);
        install(config);

        NewCookie cookie = AuthCookies.rememberMe("token");
        assertEquals(AuthCookies.REMEMBER_ME, cookie.getName());
        assertTrue(cookie.isHttpOnly());
        assertFalse(cookie.isSecure());
        assertEquals(NewCookie.SameSite.LAX, cookie.getSameSite());
        assertEquals("/", cookie.getPath());
    }

    @Test
    void rotateSessionIfPresentChangesExistingSession() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpSession session = mock(HttpSession.class);
        when(request.getSession(false)).thenReturn(session);
        AuthCookies.rotateSessionIfPresent(request);
        verify(request).changeSessionId();
    }

    private static void install(Config config) throws Exception {
        var method = AppContext.class.getDeclaredMethod("initForTest", ActiveLoggedUsers.class);
        method.setAccessible(true);
        method.invoke(null, mock(ActiveLoggedUsers.class));
        Field field = AppContext.get().getClass().getDeclaredField("config");
        field.setAccessible(true);
        field.set(AppContext.get(), config);
    }
}
