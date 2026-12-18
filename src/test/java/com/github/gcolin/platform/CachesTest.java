package com.github.gcolin.platform;

import com.github.gcolin.event.EventCache;
import com.github.gcolin.event.EventsCache;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class CachesTest {

    @Test
    void testAllCachesAreInitialized() {
        Caches caches = new Caches();

        Assertions.assertNotNull(caches.getDebtCache());
        Assertions.assertNotNull(caches.getAllEvents());
        Assertions.assertNotNull(caches.getEvent());
        Assertions.assertNotNull(caches.getEventGroups());
    }

    @Test
    void testDebtCachePutAndGet() {
        Caches caches = new Caches();

        caches.getDebtCache().put("alice@example.com", 18.75);

        Assertions.assertEquals(18.75, caches.getDebtCache().getIfPresent("alice@example.com"));
    }

    @Test
    void testEventCachesPutAndGet() {
        Caches caches = new Caches();
        EventsCache eventsCache = new EventsCache();
        EventCache eventCache = new EventCache();

        caches.getAllEvents().put("all", eventsCache);
        caches.getEvent().put("event-1", eventCache);

        Assertions.assertSame(eventsCache, caches.getAllEvents().getIfPresent("all"));
        Assertions.assertSame(eventCache, caches.getEvent().getIfPresent("event-1"));
    }

    @Test
    void namedInvalidationHelpersClearExpectedCaches() {
        Caches caches = new Caches();
        seedAll(caches);

        caches.invalidateEventLists();
        Assertions.assertNull(caches.getEvent().getIfPresent("e"));
        Assertions.assertNull(caches.getAllEvents().getIfPresent("all"));
        Assertions.assertEquals(1.0, caches.getDebtCache().getIfPresent("d"));
        Assertions.assertNotNull(caches.getEventGroups().getIfPresent("g"));
        Assertions.assertTrue(caches.getRoleCache().getIfPresent("r"));

        seedAll(caches);
        caches.invalidateEventAndDebt();
        Assertions.assertNull(caches.getEvent().getIfPresent("e"));
        Assertions.assertNull(caches.getDebtCache().getIfPresent("d"));
        Assertions.assertNotNull(caches.getAllEvents().getIfPresent("all"));
        Assertions.assertNotNull(caches.getEventGroups().getIfPresent("g"));

        seedAll(caches);
        caches.invalidateEventGroups();
        Assertions.assertNull(caches.getEvent().getIfPresent("e"));
        Assertions.assertNull(caches.getAllEvents().getIfPresent("all"));
        Assertions.assertNull(caches.getEventGroups().getIfPresent("g"));
        Assertions.assertEquals(1.0, caches.getDebtCache().getIfPresent("d"));

        seedAll(caches);
        caches.invalidateEventListsAndDebt();
        Assertions.assertNull(caches.getEvent().getIfPresent("e"));
        Assertions.assertNull(caches.getAllEvents().getIfPresent("all"));
        Assertions.assertNull(caches.getDebtCache().getIfPresent("d"));
        Assertions.assertNotNull(caches.getEventGroups().getIfPresent("g"));
        Assertions.assertTrue(caches.getRoleCache().getIfPresent("r"));

        seedAll(caches);
        caches.invalidateAll();
        Assertions.assertNull(caches.getEvent().getIfPresent("e"));
        Assertions.assertNull(caches.getAllEvents().getIfPresent("all"));
        Assertions.assertNull(caches.getDebtCache().getIfPresent("d"));
        Assertions.assertNull(caches.getEventGroups().getIfPresent("g"));
        Assertions.assertNull(caches.getRoleCache().getIfPresent("r"));
    }

    private static void seedAll(Caches caches) {
        caches.getEvent().put("e", new EventCache());
        caches.getAllEvents().put("all", new EventsCache());
        caches.getDebtCache().put("d", 1.0);
        caches.getEventGroups().put("g", java.util.List.of());
        caches.getRoleCache().put("r", true);
    }
}
