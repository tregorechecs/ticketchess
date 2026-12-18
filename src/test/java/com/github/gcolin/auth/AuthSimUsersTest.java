package com.github.gcolin.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.github.gcolin.platform.Caches;
import com.github.gcolin.platform.Config;
import java.util.Properties;
import org.junit.jupiter.api.Test;

class AuthSimUsersTest {

    @Test
    void ensureSeededCreatesOneUserPerRole() {
        AuthSimUsers registry = new AuthSimUsers();
        UserAuthorizationDao dao = mock(UserAuthorizationDao.class);
        Config config = mock(Config.class);
        Properties props = new Properties();
        props.setProperty("auth.USER_EMAIL", "test@test.com");
        props.setProperty("auth.USER_NAME", "Test");
        when(config.getProperties()).thenReturn(props);

        registry.ensureSeeded(config, dao, new Caches());

        assertEquals(RoleCode.values().length, registry.list().size());
        assertTrue(registry.findByEmail("test@test.com").isPresent());
        assertEquals(RoleCode.ADMIN, registry.findByEmail("test@test.com").get().role());
        assertTrue(registry.findByEmail("tresorier@sim.local").isPresent());
        assertTrue(registry.findByEmail("entraineur@sim.local").isPresent());
        assertTrue(registry.findByEmail("arbitre@sim.local").isPresent());
        verify(dao, times(RoleCode.values().length))
                .upsert(anyString(), any(RoleCode.class), eq(AuthorizationScopeType.GLOBAL), isNull(), isNull(), eq("auth-sim"));

        registry.ensureSeeded(config, dao, new Caches());
        assertEquals(RoleCode.values().length, registry.list().size());
        verify(dao, times(RoleCode.values().length))
                .upsert(anyString(), any(RoleCode.class), eq(AuthorizationScopeType.GLOBAL), isNull(), isNull(), eq("auth-sim"));
    }

    @Test
    void findByEmailIsCaseInsensitive() {
        AuthSimUsers registry = new AuthSimUsers();
        registry.add(new AuthSimUsers.SimUser("admin@sim.local", "Admin", RoleCode.ADMIN));
        assertTrue(registry.findByEmail("Admin@Sim.Local").isPresent());
        assertFalse(registry.findByEmail("missing@sim.local").isPresent());
    }
}
