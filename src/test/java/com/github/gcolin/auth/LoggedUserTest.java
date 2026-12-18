package com.github.gcolin.auth;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.gcolin.payment.DebtService;
import com.github.gcolin.platform.Caches;
import com.github.gcolin.platform.Config;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;

public class LoggedUserTest {

    private LoggedUser loggedUser;
    private Caches caches;
    private DebtService debtService;
    private HttpServletRequest request;
    private Config config;
    private UserAuthorizationDao userAuthorizationDao;
    private RoleResolver roleResolver;

    @BeforeEach
    void setUp() {
        caches = Mockito.mock(Caches.class);
        debtService = Mockito.mock(DebtService.class);
        request = Mockito.mock(HttpServletRequest.class);
        config = Mockito.mock(Config.class);
        userAuthorizationDao = Mockito.mock(UserAuthorizationDao.class);

        Cache<String, Boolean> roleCache = Mockito.mock(Cache.class);
        Mockito.when(caches.getRoleCache()).thenReturn(roleCache);
        Mockito.when(caches.getPermissionCache()).thenReturn(roleCache);

        roleResolver = new RoleResolver(config, userAuthorizationDao, roleCache);
        loggedUser = new LoggedUser();
        LoggedUser.wire(loggedUser, caches, debtService, request, config, roleResolver);
        loggedUser.initFromCookies();
    }

    @SuppressWarnings("unchecked")
    @Test
    public void testGetDebtUsesCacheAndDebtService() {
        Cache<String, Double> debtCache = Mockito.mock(Cache.class);

        Mockito.when(caches.getDebtCache()).thenReturn(debtCache);
        Mockito.when(debtCache.getIfPresent("bob@example.com")).thenReturn(null);
        Mockito.when(debtService.calculateDebt("bob@example.com")).thenReturn(42.5);

        loggedUser.setEmail("bob@example.com");

        Assertions.assertEquals(42.5, loggedUser.getDebt());
        Mockito.verify(debtCache).put("bob@example.com", 42.5);
    }

    @SuppressWarnings("unchecked")
    @Test
    public void testGetEventDebtUsesSeparateCacheKey() {
        Cache<String, Double> debtCache = Mockito.mock(Cache.class);

        Mockito.when(caches.getDebtCache()).thenReturn(debtCache);
        Mockito.when(debtCache.getIfPresent("alice@example.com:event")).thenReturn(null);
        Mockito.when(debtService.calculateEventDebt("alice@example.com")).thenReturn(12.0);

        loggedUser.setEmail("alice@example.com");

        Assertions.assertEquals(12.0, loggedUser.getEventDebt());
        Mockito.verify(debtCache).put("alice@example.com:event", 12.0);
    }

    @SuppressWarnings("unchecked")
    @Test
    public void testGetMembershipDebtUsesSeparateCacheKey() {
        Cache<String, Double> debtCache = Mockito.mock(Cache.class);

        Mockito.when(caches.getDebtCache()).thenReturn(debtCache);
        Mockito.when(debtCache.getIfPresent("alice@example.com:membership")).thenReturn(null);
        Mockito.when(debtService.calculateMembershipDebt(
                        Mockito.eq("alice@example.com"), Mockito.any(com.github.gcolin.club.SeasonScope.class)))
                .thenReturn(40.0);

        loggedUser.setEmail("alice@example.com");

        Assertions.assertEquals(40.0, loggedUser.getMembershipDebt());
        Mockito.verify(debtCache).put("alice@example.com:membership", 40.0);
    }

    @Test
    public void testGetDebtReturnsZeroWhenEmailMissing() {
        Assertions.assertEquals(0.0, loggedUser.getDebt());
    }

    @SuppressWarnings("unchecked")
    @Test
    public void testLegacyAdminClaimDoesNotBypassAuthorization() {
        SecretKey keys =
                Keys.hmacShaKeyFor("9f3b2a8c5d4e7f1b2c9a0d6e3f1b4c7a8d2e5f9c1b0a3d6e4f7c8b9a2d1e6f3b".getBytes());

        Mockito.when(config.getKeys()).thenReturn(keys);
        Mockito.when(config.getAdmins()).thenReturn(Collections.emptySet());
        Mockito.when(userAuthorizationDao.findActiveGlobalRoles("dev@test.com")).thenReturn(Collections.emptySet());

        String jwt = AuthTokens.issue(
                "dev@test.com",
                "Dev",
                AuthTokens.TYP_SESSION,
                AuthTokens.DEFAULT_SESSION_TTL_MS,
                Map.of("admin", true),
                keys);

        Cookie[] cookies = {new Cookie("remember_me", jwt)};
        Mockito.when(request.getCookies()).thenReturn(cookies);

        HttpSession session = Mockito.mock(HttpSession.class);
        Mockito.when(request.getSession(false)).thenReturn(session);

        Cache<String, Double> debtCache = Mockito.mock(Cache.class);
        Mockito.when(caches.getDebtCache()).thenReturn(debtCache);

        loggedUser = new LoggedUser();
        LoggedUser.wire(loggedUser, caches, debtService, request, config, roleResolver);
        loggedUser.initFromCookies();

        Assertions.assertTrue(loggedUser.isLogged());
        Assertions.assertFalse(loggedUser.isAdmin());
        Assertions.assertEquals("dev@test.com", loggedUser.getEmail());
    }

    @Test
    public void testSyncFromRememberMeCookieRestoresStaleSessionUser() {
        SecretKey keys =
                Keys.hmacShaKeyFor("9f3b2a8c5d4e7f1b2c9a0d6e3f1b4c7a8d2e5f9c1b0a3d6e4f7c8b9a2d1e6f3b".getBytes());

        Mockito.when(config.getKeys()).thenReturn(keys);
        Mockito.when(config.getAdmins()).thenReturn(Set.of("dev@test.com"));

        String jwt = AuthTokens.issue(
                "dev@test.com", "Dev", AuthTokens.TYP_SESSION, AuthTokens.DEFAULT_SESSION_TTL_MS, Map.of(), keys);

        Cookie[] cookies = {new Cookie("remember_me", jwt)};
        Mockito.when(request.getCookies()).thenReturn(cookies);

        HttpSession session = Mockito.mock(HttpSession.class);
        Mockito.when(request.getSession(false)).thenReturn(session);

        Cache<String, Double> debtCache = Mockito.mock(Cache.class);
        Mockito.when(caches.getDebtCache()).thenReturn(debtCache);

        loggedUser.setLogged(false);

        loggedUser.initFromCookies();

        Assertions.assertTrue(loggedUser.isLogged());
        Assertions.assertTrue(loggedUser.isAdmin());
        Assertions.assertEquals("dev@test.com", loggedUser.getEmail());
    }

    @SuppressWarnings("unchecked")
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    public void testInitFromCookiesUsesConfigAdminsNotJwt(boolean isAdmin) {
        SecretKey keys =
                Keys.hmacShaKeyFor("9f3b2a8c5d4e7f1b2c9a0d6e3f1b4c7a8d2e5f9c1b0a3d6e4f7c8b9a2d1e6f3b".getBytes());

        Set<String> admins = isAdmin ? Set.of("alice@example.com") : Collections.emptySet();
        Mockito.when(config.getKeys()).thenReturn(keys);
        Mockito.when(config.getAdmins()).thenReturn(admins);
        Mockito.when(userAuthorizationDao.findActiveGlobalRoles("alice@example.com"))
                .thenReturn(Collections.emptySet());

        String jwt = AuthTokens.issue(
                "alice@example.com",
                "Alice",
                AuthTokens.TYP_SESSION,
                AuthTokens.DEFAULT_SESSION_TTL_MS,
                Map.of(),
                keys);

        Cookie[] cookies = {new Cookie("remember_me", jwt)};
        Mockito.when(request.getCookies()).thenReturn(cookies);

        HttpSession session = Mockito.mock(HttpSession.class);
        Mockito.when(request.getSession(false)).thenReturn(session);

        Cache<String, Double> debtCache = Mockito.mock(Cache.class);
        Mockito.when(caches.getDebtCache()).thenReturn(debtCache);

        loggedUser = new LoggedUser();
        LoggedUser.wire(loggedUser, caches, debtService, request, config, roleResolver);
        loggedUser.initFromCookies();

        Assertions.assertTrue(loggedUser.isLogged());
        Assertions.assertEquals(isAdmin, loggedUser.isAdmin());
        Assertions.assertEquals("alice@example.com", loggedUser.getEmail());
        Assertions.assertEquals("Alice", loggedUser.getUsername());
        Mockito.verify(caches).invalidateUser("alice@example.com");
        Mockito.verify(session).setAttribute("auth.email", "alice@example.com");
    }

    @Test
    public void testRejectsDeskTicketAndMagicLoginInRememberMeCookie() {
        SecretKey keys =
                Keys.hmacShaKeyFor("9f3b2a8c5d4e7f1b2c9a0d6e3f1b4c7a8d2e5f9c1b0a3d6e4f7c8b9a2d1e6f3b".getBytes());
        Mockito.when(config.getKeys()).thenReturn(keys);

        String desk = AuthTokens.issue(
                "desk@test.com",
                "desk@test.com",
                AuthTokens.TYP_DESK,
                60_000,
                Map.of("scope", AuthTokens.TYP_DESK),
                keys);
        String magic = AuthTokens.issue(
                "magic@test.com", "Magic", AuthTokens.TYP_MAGIC_LOGIN, 60_000, Map.of(), keys);

        for (String jwt : List.of(desk, magic)) {
            Mockito.when(request.getCookies()).thenReturn(new Cookie[] {new Cookie("remember_me", jwt)});
            loggedUser = new LoggedUser();
            LoggedUser.wire(loggedUser, caches, debtService, request, config, roleResolver);
            loggedUser.initFromCookies();
            Assertions.assertFalse(loggedUser.isLogged());
            Assertions.assertNull(loggedUser.getEmail());
        }
    }

    @Test
    public void testArbitreCanManageEvents() {
        loggedUser.setEmail("arbiter@example.com");
        Mockito.when(config.getAdmins()).thenReturn(Collections.emptySet());
        Mockito.when(userAuthorizationDao.findActiveGlobalRoles("arbiter@example.com"))
                .thenReturn(EnumSet.of(RoleCode.ARBITRE));

        Assertions.assertTrue(loggedUser.hasRole(RoleCode.ARBITRE));
        Assertions.assertTrue(loggedUser.canViewEventConfig());
        Assertions.assertTrue(loggedUser.canManageEvents());
        Assertions.assertFalse(loggedUser.hasRole(RoleCode.TRESORIER));
    }
}
