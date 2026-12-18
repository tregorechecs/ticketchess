package com.github.gcolin.auth;

import com.github.gcolin.platform.Caches;
import com.github.gcolin.platform.Config;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;

/** In-memory selectable identities for {@code /auth-sim} (dev / testmode only). */
public class AuthSimUsers {

    public record SimUser(String email, String name, RoleCode role) {}

    private final CopyOnWriteArrayList<SimUser> users = new CopyOnWriteArrayList<>();

    public List<SimUser> list() {
        return Collections.unmodifiableList(new ArrayList<>(users));
    }

    public boolean isEmpty() {
        return users.isEmpty();
    }

    /** Test / manual registration of a selectable sim identity. */
    public void add(SimUser user) {
        if (user != null) {
            users.add(user);
        }
    }

    public Optional<SimUser> findByEmail(String email) {
        if (email == null || email.isBlank()) {
            return Optional.empty();
        }
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        return users.stream().filter(u -> u.email().equals(normalized)).findFirst();
    }

    /**
     * When the registry is empty, create one user per {@link RoleCode} and upsert a GLOBAL grant so
     * {@link RoleResolver} can enforce rights. ADMIN reuses {@code auth.USER_EMAIL} so it stays a
     * platform admin when listed in {@code admins}.
     */
    public synchronized void ensureSeeded(Config config, UserAuthorizationDao dao, Caches caches) {
        if (!users.isEmpty()) {
            return;
        }
        List<SimUser> seeded = new ArrayList<>();
        for (RoleCode role : RoleCode.values()) {
            String email;
            String name;
            if (role == RoleCode.ADMIN) {
                Properties props = config != null ? config.getProperties() : null;
                email = props != null
                        ? props.getProperty("auth.USER_EMAIL", "admin@sim.local")
                        : "admin@sim.local";
                name = props != null ? props.getProperty("auth.USER_NAME", "Admin") : "Admin";
            } else {
                email = role.name().toLowerCase(Locale.ROOT) + "@sim.local";
                name = displayName(role);
            }
            email = email.trim().toLowerCase(Locale.ROOT);
            seeded.add(new SimUser(email, name, role));
            dao.upsert(email, role, AuthorizationScopeType.GLOBAL, null, null, "auth-sim");
        }
        users.addAll(seeded);
        if (caches != null && caches.getRoleCache() != null) {
            caches.getRoleCache().invalidateAll();
        }
    }

    private static String displayName(RoleCode role) {
        String raw = role.name().toLowerCase(Locale.ROOT);
        return Character.toUpperCase(raw.charAt(0)) + raw.substring(1);
    }
}
