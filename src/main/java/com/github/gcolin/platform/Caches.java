package com.github.gcolin.platform;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.gcolin.event.EventCache;
import com.github.gcolin.event.EventsCache;
import java.util.List;
import java.util.concurrent.TimeUnit;

public class Caches {
    private final Cache<String, Double> debtCache;
    private final Cache<String, Boolean> permissionCache;
    private final Cache<String, EventsCache> allEvents;
    private final Cache<String, EventCache> event;
    private final Cache<String, List<SelectItem>> eventGroups;

    public Caches() {
        debtCache = Caffeine.newBuilder()
                .maximumSize(1000)
                .expireAfterWrite(20, TimeUnit.MINUTES)
                .build();

        permissionCache = Caffeine.newBuilder()
                .maximumSize(5000)
                .expireAfterWrite(20, TimeUnit.MINUTES)
                .build();

        allEvents = Caffeine.newBuilder()
                .maximumSize(100)
                .expireAfterWrite(20, TimeUnit.MINUTES)
                .build();

        event = Caffeine.newBuilder()
                .maximumSize(100)
                .expireAfterWrite(20, TimeUnit.MINUTES)
                .build();

        eventGroups = Caffeine.newBuilder()
                .maximumSize(100)
                .expireAfterWrite(20, TimeUnit.MINUTES)
                .build();
    }

    public Cache<String, EventsCache> getAllEvents() {
        return allEvents;
    }

    public Cache<String, Double> getDebtCache() {
        return debtCache;
    }

    public Cache<String, Boolean> getPermissionCache() {
        return permissionCache;
    }

    public Cache<String, Boolean> getRoleCache() {
        return permissionCache;
    }

    public Cache<String, EventCache> getEvent() {
        return event;
    }

    public Cache<String, List<SelectItem>> getEventGroups() {
        return eventGroups;
    }

    /** Invalidates debt and role cache entries for one user (avoids global cache thrash on login). */
    public void invalidateUser(String email) {
        if (email == null || email.isBlank()) {
            return;
        }
        String normalized = email.trim().toLowerCase();
        debtCache.invalidate(email);
        debtCache.invalidate(normalized);
        debtCache.invalidate(email + ":event");
        debtCache.invalidate(normalized + ":event");
        debtCache.invalidate(email + ":membership");
        debtCache.invalidate(normalized + ":membership");
        String prefix = normalized + "|";
        for (String key : permissionCache.asMap().keySet()) {
            if (key != null && key.regionMatches(true, 0, prefix, 0, prefix.length())) {
                permissionCache.invalidate(key);
            }
        }
    }

    /** Clears per-event detail and all-events list caches. */
    public void invalidateEventLists() {
        event.invalidateAll();
        allEvents.invalidateAll();
    }

    /** Clears per-event detail and debt caches (registration / subscription side effects). */
    public void invalidateEventAndDebt() {
        event.invalidateAll();
        debtCache.invalidateAll();
    }

    /** Clears event, all-events, and event-group caches after group mutations. */
    public void invalidateEventGroups() {
        event.invalidateAll();
        allEvents.invalidateAll();
        eventGroups.invalidateAll();
    }

    /** Clears event lists and debt (dashboard / admin subscription mutations). */
    public void invalidateEventListsAndDebt() {
        event.invalidateAll();
        allEvents.invalidateAll();
        debtCache.invalidateAll();
    }

    /** Clears every application cache (admin clear-cache). */
    public void invalidateAll() {
        debtCache.invalidateAll();
        permissionCache.invalidateAll();
        allEvents.invalidateAll();
        event.invalidateAll();
        eventGroups.invalidateAll();
    }
}
