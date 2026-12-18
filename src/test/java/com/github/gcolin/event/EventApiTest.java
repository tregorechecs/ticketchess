package com.github.gcolin.event;

import com.github.gcolin.platform.ApiTestBase;

import com.github.gcolin.platform.RequestContext;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.github.gcolin.platform.TestContext;
import com.github.gcolin.platform.Config;
import com.github.gcolin.event.Event;
import com.github.gcolin.event.EventCollection;
import com.github.gcolin.event.EventCollectionOptionType;
import com.github.gcolin.event.EventOption;
import com.github.gcolin.event.EventOptionType;
import com.github.gcolin.registration.PlayerPendingSubscription;
import com.github.gcolin.registration.PlayerSubscription;
import com.github.gcolin.player.DisplayPlayer;
import com.github.gcolin.event.EventStatus;
import com.github.gcolin.player.IPlayer;
import com.github.gcolin.registration.PlayerSubscriptionStatus;
import com.github.gcolin.platform.SelectItem;
import com.github.gcolin.platform.Caches;
import com.github.gcolin.club.ClubSeasonFilter;
import com.github.gcolin.club.SeasonScope;
import com.github.gcolin.event.EventGroupFilter;
import com.github.gcolin.player.Find;
import com.github.gcolin.auth.LoggedUser;
import com.github.gcolin.auth.RoleCode;
import com.github.gcolin.registration.RegisterService;
import com.github.gcolin.event.EventCollectionDao;
import com.github.gcolin.event.EventCollectionOptionDao;
import com.github.gcolin.event.EventDao;
import com.github.gcolin.event.EventGroupDao;
import com.github.gcolin.event.EventOptionDao;
import com.github.gcolin.payment.PaymentDao;
import com.github.gcolin.registration.PlayerPendingSubscriptionDao;
import com.github.gcolin.registration.PlayerSubscriptionDao;
import com.github.gcolin.event.EventCache;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriBuilder;
import jakarta.ws.rs.core.UriInfo;
import java.lang.reflect.Field;
import java.net.URI;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import com.github.gcolin.platform.MustacheHtml;

class EventApiTest extends ApiTestBase {

    @Test
    void eventsShouldUseCacheOnSecondCall() throws Exception {
        EventApi api = new EventApi();
        Caches caches = new Caches();
        EventDao eventDao = mock(EventDao.class);
        EventGroupFilter eventGroupFilter = mock(EventGroupFilter.class);
        ClubSeasonFilter clubSeasonFilter = mock(ClubSeasonFilter.class);

        Event event = new Event();
        event.setId(1);

        when(eventDao.findByStatus(eq(EventStatus.ACTIVE), any(SeasonScope.class))).thenReturn(List.of(event));
        when(eventGroupFilter.getAll(null)).thenReturn(List.<SelectItem>of());
        when(clubSeasonFilter.resolve(null)).thenReturn(SeasonScope.all());

        try (TestContext tc = TestContext.open(app -> {
            app.setCaches(caches);
        }, ctx -> {
            ctx.setEventDao(eventDao);
            ctx.setEventGroupFilter(eventGroupFilter);
            ctx.setClubSeasonFilter(clubSeasonFilter);
        })) {

            MustacheHtml first = api.events("ACTIVE", null);
            MustacheHtml second = api.events("ACTIVE", null);

            assertEquals("event/events.mustache", first.getTemplate());
            assertEquals("event/events.mustache", second.getTemplate());
            verify(eventDao, times(1)).findByStatus(eq(EventStatus.ACTIVE), any(SeasonScope.class));
            verify(eventDao, times(1)).detachAll(anyList());
        }
    }

    @Test
    void eventsShouldRedirectToCategoryWithOpenTournamentsWhenDefaultIsEmpty() throws Exception {
        EventApi api = new EventApi();
        Caches caches = new Caches();
        EventDao eventDao = mock(EventDao.class);
        EventGroupDao eventGroupDao = mock(EventGroupDao.class);
        ClubSeasonFilter clubSeasonFilter = mock(ClubSeasonFilter.class);

        EventGroup emptyFirst = new EventGroup();
        emptyFirst.setId(1);
        emptyFirst.setName("A-vide");
        emptyFirst.setShortname("a-vide");
        EventGroup withOpen = new EventGroup();
        withOpen.setId(2);
        withOpen.setName("B-ouvert");
        withOpen.setShortname("b-ouvert");

        Event openEvent = new Event();
        openEvent.setId(10);

        when(eventDao.findByStatus(eq(EventStatus.ACTIVE), any(SeasonScope.class))).thenReturn(List.of());
        when(eventDao.findByStatus(eq(EventStatus.ACTIVE), eq(emptyFirst), any(SeasonScope.class)))
                .thenReturn(List.of());
        when(eventDao.findByStatus(eq(EventStatus.ACTIVE), eq(withOpen), any(SeasonScope.class)))
                .thenReturn(List.of(openEvent));
        when(eventGroupDao.all()).thenReturn(List.of(withOpen, emptyFirst));
        when(clubSeasonFilter.resolve(null)).thenReturn(SeasonScope.all());
        when(clubSeasonFilter.effectiveSeasonId(null)).thenReturn(null);

        URI redirectTarget = URI.create("http://localhost:8080/event/b-ouvert?status=ACTIVE");
        try (TestContext tc = TestContext.open(app -> {
            app.setCaches(caches);
        }, ctx -> {
            ctx.setEventDao(eventDao);
            ctx.setEventGroupDao(eventGroupDao);
            ctx.setClubSeasonFilter(clubSeasonFilter);
            ctx.setUriInfo(mockUriInfo(redirectTarget));
        })) {

            WebApplicationException ex = assertThrows(
                    WebApplicationException.class, () -> api.events("ACTIVE", null));
            assertEquals(Response.Status.SEE_OTHER.getStatusCode(), ex.getResponse().getStatus());
            assertEquals(redirectTarget, ex.getResponse().getLocation());
            verify(eventDao).findByStatus(eq(EventStatus.ACTIVE), eq(emptyFirst), any(SeasonScope.class));
            verify(eventDao).findByStatus(eq(EventStatus.ACTIVE), eq(withOpen), any(SeasonScope.class));
        }
    }

    @Test
    void eventsShouldNotRedirectWhenNoCategoryHasOpenTournaments() throws Exception {
        EventApi api = new EventApi();
        Caches caches = new Caches();
        EventDao eventDao = mock(EventDao.class);
        EventGroupDao eventGroupDao = mock(EventGroupDao.class);
        EventGroupFilter eventGroupFilter = mock(EventGroupFilter.class);
        ClubSeasonFilter clubSeasonFilter = mock(ClubSeasonFilter.class);

        EventGroup rapid = new EventGroup();
        rapid.setId(1);
        rapid.setName("Rapide");
        rapid.setShortname("rapide");

        when(eventDao.findByStatus(eq(EventStatus.ACTIVE), any(SeasonScope.class))).thenReturn(List.of());
        when(eventDao.findByStatus(eq(EventStatus.ACTIVE), eq(rapid), any(SeasonScope.class))).thenReturn(List.of());
        when(eventGroupDao.all()).thenReturn(List.of(rapid));
        when(eventGroupFilter.getAll(null)).thenReturn(List.of());
        when(clubSeasonFilter.resolve(null)).thenReturn(SeasonScope.all());
        when(clubSeasonFilter.effectiveSeasonId(null)).thenReturn(null);

        try (TestContext tc = TestContext.open(app -> {
            app.setCaches(caches);
        }, ctx -> {
            ctx.setEventDao(eventDao);
            ctx.setEventGroupDao(eventGroupDao);
            ctx.setEventGroupFilter(eventGroupFilter);
            ctx.setClubSeasonFilter(clubSeasonFilter);
        })) {

            MustacheHtml page = api.events("ACTIVE", null);
            assertEquals("event/events.mustache", page.getTemplate());
            assertEquals(List.of(), page.getModel().get("events"));
        }
    }

    @Test
    void eventsShouldNotRedirectForNonActiveStatusWhenDefaultIsEmpty() throws Exception {
        EventApi api = new EventApi();
        Caches caches = new Caches();
        EventDao eventDao = mock(EventDao.class);
        EventGroupFilter eventGroupFilter = mock(EventGroupFilter.class);
        ClubSeasonFilter clubSeasonFilter = mock(ClubSeasonFilter.class);

        when(eventDao.findByStatus(eq(EventStatus.ONGOING), any(SeasonScope.class))).thenReturn(List.of());
        when(eventGroupFilter.getAll(null)).thenReturn(List.of());
        when(clubSeasonFilter.resolve(null)).thenReturn(SeasonScope.all());
        when(clubSeasonFilter.effectiveSeasonId(null)).thenReturn(null);

        try (TestContext tc = TestContext.open(app -> {
            app.setCaches(caches);
        }, ctx -> {
            ctx.setEventDao(eventDao);
            ctx.setEventGroupFilter(eventGroupFilter);
            ctx.setClubSeasonFilter(clubSeasonFilter);
        })) {

            MustacheHtml page = api.events("ONGOING", null);
            assertEquals("event/events.mustache", page.getTemplate());
            verify(eventDao, times(0)).findByStatus(eq(EventStatus.ACTIVE), any(EventGroup.class), any(SeasonScope.class));
        }
    }

    @Test
    void eventByIdShouldUseCacheOnSecondCall() throws Exception {
        EventApi api = new EventApi();
        Caches caches = new Caches();
        EventDao eventDao = mock(EventDao.class);

        Event event = new Event();
        event.setId(33);
        EventCache eventCache = new EventCache();
        eventCache.event = event;
        eventCache.players = List.of();
        eventCache.eventInfo = "details";

        when(eventDao.buildCache(33)).thenReturn(eventCache);

        try (TestContext tc = TestContext.open(app -> {
            app.setCaches(caches);
        }, ctx -> {
            ctx.setEventDao(eventDao);
        })) {

            MustacheHtml first = api.event(33, "ok");
            MustacheHtml second = api.event(33, "ok");

            assertEquals("event/event.mustache", first.getTemplate());
            assertEquals("event/event.mustache", second.getTemplate());
            assertEquals(event, first.getModel().get("event"));
            assertEquals(List.of(), first.getModel().get("missingPlayers"));
            verify(eventDao, times(1)).buildCache(33);
        }
    }

    @Test
    void eventByIdShouldHideCancelledPlayers() throws Exception {
        EventApi api = new EventApi();
        Caches caches = new Caches();
        EventDao eventDao = mock(EventDao.class);

        Event event = new Event();
        event.setId(44);
        PlayerSubscription active = new PlayerSubscription();
        active.setId(1);
        active.setStatus(PlayerSubscriptionStatus.PAID);
        PlayerSubscription cancelled = new PlayerSubscription();
        cancelled.setId(2);
        cancelled.setStatus(PlayerSubscriptionStatus.CANCELLED);

        EventCache eventCache = new EventCache();
        eventCache.event = event;
        eventCache.eventInfo = "details";
        eventCache.players = List.of();

        when(eventDao.buildCache(44)).thenReturn(eventCache);

        try (TestContext tc = TestContext.open(app -> {
            app.setCaches(caches);
        }, ctx -> {
            ctx.setEventDao(eventDao);
        })) {

            MustacheHtml html = api.event(44, null);

            assertEquals("event/event.mustache", html.getTemplate());
            assertEquals(event, html.getModel().get("event"));
        }
    }

    @Test
    void editWithIdShouldIncludeDescriptionAndOptions() throws Exception {
        EventApi api = new EventApi();
        EventDao eventDao = mock(EventDao.class);
        EventOptionDao eventOptionDao = mock(EventOptionDao.class);
        EventCollectionDao eventCollectionDao = mock(EventCollectionDao.class);
        EventGroupDao eventGroupDao = mock(EventGroupDao.class);

        Event event = new Event();
        event.setId(5);
        event.setName("Open");
        event.setDescription("hello");

        EventOption option = new EventOption();
        option.setOptionType(EventOptionType.FFE_ID);
        option.setValue("abc");

        when(eventDao.find(5)).thenReturn(event);
        when(eventOptionDao.findByEventId(5)).thenReturn(List.of(option));
        when(eventCollectionDao.allOrdered()).thenReturn(List.of());
        when(eventGroupDao.all()).thenReturn(List.of());


        LoggedUser loggedUser = mock(LoggedUser.class);
        when(loggedUser.hasRole(RoleCode.ARBITRE)).thenReturn(true);
        try (TestContext tc = TestContext.openRequest(ctx -> {
            ctx.setEventDao(eventDao);
            ctx.setEventOptionDao(eventOptionDao);
            ctx.setEventGroupDao(eventGroupDao);
            ctx.setEventCollectionDao(eventCollectionDao);
            ctx.setLoggedUser(loggedUser);
        })) {

            MustacheHtml html = api.edit(5, "save");
            Map<String, Object> model = html.getModel();

            assertEquals("event/eventEdit.mustache", html.getTemplate());
            assertEquals(event, model.get("event"));
            assertEquals("hello", ((Event) model.get("event")).getDescription());
            assertEquals("save", model.get("success"));
            @SuppressWarnings("unchecked")
            Map<String, String> options = (Map<String, String>) model.get("eventOptions");
            assertEquals("abc", options.get("FFE_ID"));
        }
    }

    @Test
    void editWithoutIdShouldReturnEventEditTemplate() {
        EventApi api = new EventApi();

        EventCollectionDao eventCollectionDao = mock(EventCollectionDao.class);
        EventGroupDao eventGroupDao = mock(EventGroupDao.class);
        when(eventCollectionDao.allOrdered()).thenReturn(List.of());
        when(eventGroupDao.all()).thenReturn(List.of());

        LoggedUser loggedUser = mock(LoggedUser.class);
        when(loggedUser.hasRole(RoleCode.ARBITRE)).thenReturn(true);

        try (TestContext tc = TestContext.openRequest(ctx -> {
            ctx.setEventGroupDao(eventGroupDao);
            ctx.setEventCollectionDao(eventCollectionDao);
            ctx.setLoggedUser(loggedUser);
        })) {
            MustacheHtml html = api.edit(null, null);

            assertEquals("event/eventEdit.mustache", html.getTemplate());
            assertTrue(html.getModel().get("event") instanceof Event);
        }
    }

    @Test
    void postEventEditDescriptionOnlyShouldUpdateInfoAndRedirect() throws Exception {
        EventApi api = new EventApi();
        EventDao eventDao = mock(EventDao.class);

        try (TestContext tc = TestContext.open(app -> {
            app.setCaches(new Caches());
        }, ctx -> {
            ctx.setEventOptionDao(mock(EventOptionDao.class));
            ctx.setEventDao(eventDao);
        })) {
            RequestContext.require().setUriInfo(mockUriInfo(URI.create("http://localhost:8080/event/9/edit?success=save")));

            Response response = api.postEventEdit(
                    true, false, 9, "desc", null, null, null, null, null, null, null, null, null, null, null, null,
                    null, null, null, null, null, null, null, null, null);

            assertEquals(303, response.getStatus());
            assertEquals(URI.create("http://localhost:8080/event/9/edit?success=save"), response.getLocation());
            verify(eventDao).updateDescription(9, "desc");
        }
    }

    @Test
    void previewDescriptionShouldRenderMarkdown() {
        EventApi api = new EventApi();

        Response response = api.previewDescription(7, "**bold** text");

        assertEquals(200, response.getStatus());
        assertEquals("<p><strong>bold</strong> text</p>\n", response.getEntity());
    }

    @Test
    void postEventEditOptionsOnlyShouldUpdateOptionsAndRedirect() throws Exception {
        EventApi api = new EventApi();
        EventOptionDao optionDao = mock(EventOptionDao.class);

        try (TestContext tc = TestContext.open(app -> {
            app.setCaches(new Caches());
        }, ctx -> {
            ctx.setEventOptionDao(optionDao);
            ctx.setEventDao(mock(EventDao.class));
        })) {
            RequestContext.require().setUriInfo(mockUriInfo(URI.create("http://localhost:8080/event/11/edit?success=save")));

            Response response = api.postEventEdit(
                    false, true, 11, null, "login", null, null, "pwd", null, null, null, null, null, null, null,
                    null, null, null, null, null, null, null, null, "1", "1");

            assertEquals(303, response.getStatus());
            assertEquals(URI.create("http://localhost:8080/event/11/edit?success=save"), response.getLocation());
            verify(optionDao).setOption(11, EventOptionType.FFE_ID, "login");
            verify(optionDao).setOption(11, EventOptionType.FFE_PASSWORD, "pwd");
            verify(optionDao).setOption(11, EventOptionType.POINTAGE, "1");
            verify(optionDao).setOption(11, EventOptionType.AUTO_UPLOAD_PAPI, "1");
        }
    }

    @Test
    void unregisterShouldThrowWhenPlayerNotFound() throws Exception {
        EventApi api = new EventApi();
        Caches caches = new Caches();
        RegisterService registerService = mock(RegisterService.class);
        EventDao eventDao = mock(EventDao.class);
        PlayerSubscriptionDao subDao = mock(PlayerSubscriptionDao.class);
        LoggedUser user = mock(LoggedUser.class);

        Event event = new Event();
        event.setId(12);

        when(eventDao.find(12)).thenReturn(event);
        when(subDao.findByEventAndNrffe(event, "A1")).thenReturn(null);
        when(user.getEmail()).thenReturn("u@test.com");

        try (TestContext tc = TestContext.open(app -> {
            app.setCaches(caches);
        }, ctx -> {
            ctx.setRegisterService(registerService);
            ctx.setEventDao(eventDao);
            ctx.setPlayerSubscriptionDao(subDao);
            ctx.setLoggedUser(user);
        })) {
            RequestContext.require().setUriInfo(mockUriInfo(URI.create("http://localhost:8080/event/my")));

            WebApplicationException ex = assertThrows(WebApplicationException.class, () -> api.unregister(12, "A1"));

            assertEquals(404, ex.getResponse().getStatus());
            assertNotNull(ex.getMessage());
        }
    }

    @Test
    void unregisterShouldRejectOtherUsersSubscription() throws Exception {
        EventApi api = new EventApi();
        EventDao eventDao = mock(EventDao.class);
        PlayerSubscriptionDao subDao = mock(PlayerSubscriptionDao.class);
        LoggedUser user = mock(LoggedUser.class);

        Event event = new Event();
        event.setId(12);
        PlayerSubscription sub = new PlayerSubscription();
        sub.setCreationUser("owner@test.com");

        when(eventDao.find(12)).thenReturn(event);
        when(subDao.findByEventAndNrffe(event, "A1")).thenReturn(sub);
        when(user.getEmail()).thenReturn("attacker@test.com");

        try (TestContext tc = TestContext.openRequest(ctx -> {
            ctx.setEventDao(eventDao);
            ctx.setPlayerSubscriptionDao(subDao);
            ctx.setLoggedUser(user);
        })) {

            WebApplicationException ex = assertThrows(WebApplicationException.class, () -> api.unregister(12, "A1"));

            assertEquals(403, ex.getResponse().getStatus());
        }
    }

    @Test
    void unregisterShouldRedirectToMyEventsWhenSuccess() throws Exception {
        EventApi api = new EventApi();
        Caches caches = new Caches();
        RegisterService registerService = mock(RegisterService.class);
        EventDao eventDao = mock(EventDao.class);
        PlayerSubscriptionDao subDao = mock(PlayerSubscriptionDao.class);
        LoggedUser user = mock(LoggedUser.class);

        Event event = new Event();
        event.setId(20);
        PlayerSubscription sub = new PlayerSubscription();
        sub.setCreationUser("u@test.com");

        EventCache cache = new EventCache();
        cache.event = event;
        caches.getEvent().put("20", cache);

        when(eventDao.find(20)).thenReturn(event);
        when(subDao.findByEventAndNrffe(event, "B2")).thenReturn(sub);
        when(user.getEmail()).thenReturn("u@test.com");
        when(registerService.unregisterPlayerToEvent(20, "B2")).thenReturn(true);

        try (TestContext tc = TestContext.open(app -> {
            app.setCaches(caches);
        }, ctx -> {
            ctx.setRegisterService(registerService);
            ctx.setEventDao(eventDao);
            ctx.setPlayerSubscriptionDao(subDao);
            ctx.setLoggedUser(user);
        })) {
            RequestContext.require().setUriInfo(mockUriInfo(URI.create("http://localhost:8080/event/my")));

            Response response = api.unregister(20, "B2");

            assertEquals(303, response.getStatus());
            assertEquals(URI.create("http://localhost:8080/event/my"), response.getLocation());
        }
    }

    @Test
    void myeventsShouldExposePendingQueueEvents() throws Exception {
        EventApi api = new EventApi();

        PlayerSubscriptionDao subscriptionDao = mock(PlayerSubscriptionDao.class);
        PlayerPendingSubscriptionDao pendingDao = mock(PlayerPendingSubscriptionDao.class);
        LoggedUser user = mock(LoggedUser.class);
        Find find = mock(Find.class);
        PaymentDao paymentDao = mock(PaymentDao.class);

        Event event = new Event();
        event.setId(2);
        event.setName("Pending Event");

        PlayerPendingSubscription pending = new PlayerPendingSubscription();
        pending.setEvent(event);
        pending.setNrFfe("123456");
        pending.setCreationUser("u@test.com");

        IPlayer player = mock(IPlayer.class);
        when(player.getName()).thenReturn("Doe");
        when(player.getFirstname()).thenReturn("John");
        when(player.getCategory()).thenReturn("S");
        when(player.getLicence()).thenReturn("123456A");
        when(player.getNrffe()).thenReturn("123456");
        when(player.getFide()).thenReturn("");
        when(player.getRating()).thenReturn("1500");
        when(player.isEditable()).thenReturn(false);

        when(user.getEmail()).thenReturn("u@test.com");
        when(subscriptionDao.findByCreationUserWithEvents("u@test.com")).thenReturn(List.of());
        when(pendingDao.findByCreationUserWithEvent("u@test.com")).thenReturn(List.of(pending));
        when(find.player("123456", null)).thenReturn(player);
        when(paymentDao.findAllPaidNotFreeByUser("u@test.com")).thenReturn(List.of());

        try (TestContext tc = TestContext.open(app -> {
            app.setConfig(mockConfig());
        }, ctx -> {
            ctx.setPlayerSubscriptionDao(subscriptionDao);
            ctx.setPlayerPendingSubscriptionDao(pendingDao);
            ctx.setLoggedUser(user);
            ctx.setFind(find);
            ctx.setPaymentDao(paymentDao);
        })) {
            RequestContext.require().setUriInfo(mockUriInfo(URI.create("http://localhost:8080/event/my?display=all")));

            MustacheHtml html = api.myevents(null, "all");

            assertEquals("event/myevents.mustache", html.getTemplate());
            @SuppressWarnings("unchecked")
            List<Event> pendingEvents = (List<Event>) html.getModel().get("pendingEvents");
            assertEquals(1, pendingEvents.size());
            assertEquals("Pending Event", pendingEvents.get(0).getName());
            assertEquals(1, pendingEvents.get(0).getPlayers().size());
        }
    }

    @Test
    void myeventsShouldUseCollectionQueuePositionWhenCollectionHasMaxSubscriptions() throws Exception {
        EventApi api = new EventApi();

        PlayerSubscriptionDao subscriptionDao = mock(PlayerSubscriptionDao.class);
        PlayerPendingSubscriptionDao pendingDao = mock(PlayerPendingSubscriptionDao.class);
        EventCollectionOptionDao eventCollectionOptionDao = mock(EventCollectionOptionDao.class);
        LoggedUser user = mock(LoggedUser.class);
        Find find = mock(Find.class);
        PaymentDao paymentDao = mock(PaymentDao.class);

        EventCollection eventCollection = new EventCollection();
        eventCollection.setId(10);

        Event eventA = new Event();
        eventA.setId(1);
        eventA.setName("Event A");
        eventA.setEventCollection(eventCollection);

        Event eventB = new Event();
        eventB.setId(2);
        eventB.setName("Event B");
        eventB.setEventCollection(eventCollection);

        PlayerPendingSubscription pendingAhead = new PlayerPendingSubscription();
        pendingAhead.setId(100);
        pendingAhead.setEvent(eventA);
        pendingAhead.setNrFfe("111111");
        pendingAhead.setCreationUser("other@test.com");

        PlayerPendingSubscription pendingCurrent = new PlayerPendingSubscription();
        pendingCurrent.setId(101);
        pendingCurrent.setEvent(eventB);
        pendingCurrent.setNrFfe("123456");
        pendingCurrent.setCreationUser("u@test.com");

        IPlayer player = mock(IPlayer.class);
        when(player.getName()).thenReturn("Doe");
        when(player.getFirstname()).thenReturn("John");
        when(player.getCategory()).thenReturn("S");
        when(player.getLicence()).thenReturn("123456A");
        when(player.getNrffe()).thenReturn("123456");
        when(player.getFide()).thenReturn("");
        when(player.getRating()).thenReturn("1500");
        when(player.isEditable()).thenReturn(false);

        when(user.getEmail()).thenReturn("u@test.com");
        when(subscriptionDao.findByCreationUserWithEvents("u@test.com")).thenReturn(List.of());
        when(pendingDao.findByCreationUserWithEvent("u@test.com")).thenReturn(List.of(pendingCurrent));
        when(pendingDao.findByEventCollection(10)).thenReturn(List.of(pendingAhead, pendingCurrent));
        when(eventCollectionOptionDao.findIntOptionValue(10, EventCollectionOptionType.MAX_SUBSCRIPTIONS))
                .thenReturn(5);
        when(find.player("123456", null)).thenReturn(player);
        when(paymentDao.findAllPaidNotFreeByUser("u@test.com")).thenReturn(List.of());

        try (TestContext tc = TestContext.open(app -> {
            app.setConfig(mockConfig());
        }, ctx -> {
            ctx.setPlayerSubscriptionDao(subscriptionDao);
            ctx.setPlayerPendingSubscriptionDao(pendingDao);
            ctx.setEventCollectionOptionDao(eventCollectionOptionDao);
            ctx.setLoggedUser(user);
            ctx.setFind(find);
            ctx.setPaymentDao(paymentDao);
        })) {
            RequestContext.require().setUriInfo(mockUriInfo(URI.create("http://localhost:8080/event/my?display=all")));

            MustacheHtml html = api.myevents(null, "all");

            @SuppressWarnings("unchecked")
            List<Event> pendingEvents = (List<Event>) html.getModel().get("pendingEvents");
            assertEquals(1, pendingEvents.size());
            DisplayPlayer pendingPlayer = pendingEvents.get(0).getPlayers().get(0);
            assertEquals(1, pendingPlayer.getPendingQueueAhead());
        }
    }

    @Test
    void updateEventCollectionVariantShouldRejectIneligibleTarget() throws Exception {
        EventApi api = new EventApi();
        PlayerSubscriptionDao subDao = mock(PlayerSubscriptionDao.class);
        EventDao eventDao = mock(EventDao.class);
        EventOptionDao optionDao = mock(EventOptionDao.class);
        Find find = mock(Find.class);
        LoggedUser user = mock(LoggedUser.class);

        EventCollection collection = new EventCollection();
        collection.setId(7);

        Event current = new Event();
        current.setId(1);
        current.setEventCollection(collection);
        current.setEventType(EventType.STANDARD);

        Event target = new Event();
        target.setId(2);
        target.setEventCollection(collection);
        target.setEventType(EventType.STANDARD);
        target.setSubscriptions(List.of());

        PlayerSubscription sub = new PlayerSubscription();
        sub.setId(10);
        sub.setEvent(current);
        sub.setNrFfe("A1");
        sub.setCreationUser("owner@test.com");

        IPlayer player = mock(IPlayer.class);
        when(player.getRating()).thenReturn("1000");

        EventOption minElo = new EventOption();
        minElo.setOptionType(EventOptionType.MIN_ELO);
        minElo.setValue("1500");

        when(subDao.find(10)).thenReturn(sub);
        when(eventDao.find(2)).thenReturn(target);
        when(optionDao.findByEventId(2)).thenReturn(List.of(minElo));
        when(find.player("A1", null)).thenReturn(player);
        when(user.getEmail()).thenReturn("owner@test.com");

        try (TestContext tc = TestContext.open(app -> app.setCaches(new Caches()), ctx -> {
            ctx.setPlayerSubscriptionDao(subDao);
            ctx.setEventDao(eventDao);
            ctx.setEventOptionDao(optionDao);
            ctx.setFind(find);
            ctx.setLoggedUser(user);
        })) {
            WebApplicationException ex = assertThrows(
                    WebApplicationException.class, () -> api.updateEventCollectionVariant(10, 7, 2));
            assertEquals(400, ex.getResponse().getStatus());
        }
    }

    @Test
    void updateEventCollectionVariantShouldAllowEligibleTarget() throws Exception {
        EventApi api = new EventApi();
        PlayerSubscriptionDao subDao = mock(PlayerSubscriptionDao.class);
        EventDao eventDao = mock(EventDao.class);
        EventOptionDao optionDao = mock(EventOptionDao.class);
        Find find = mock(Find.class);
        LoggedUser user = mock(LoggedUser.class);

        EventCollection collection = new EventCollection();
        collection.setId(7);

        Event current = new Event();
        current.setId(1);
        current.setEventCollection(collection);
        current.setEventType(EventType.STANDARD);

        Event target = new Event();
        target.setId(2);
        target.setEventCollection(collection);
        target.setEventType(EventType.STANDARD);
        target.setSubscriptions(List.of());

        PlayerSubscription sub = new PlayerSubscription();
        sub.setId(10);
        sub.setEvent(current);
        sub.setNrFfe("A1");
        sub.setCreationUser("owner@test.com");

        IPlayer player = mock(IPlayer.class);
        when(player.getRating()).thenReturn("1600");

        when(subDao.find(10)).thenReturn(sub);
        when(eventDao.find(2)).thenReturn(target);
        when(optionDao.findByEventId(2)).thenReturn(List.of());
        when(find.player("A1", null)).thenReturn(player);
        when(user.getEmail()).thenReturn("owner@test.com");

        try (TestContext tc = TestContext.open(app -> app.setCaches(new Caches()), ctx -> {
            ctx.setPlayerSubscriptionDao(subDao);
            ctx.setEventDao(eventDao);
            ctx.setEventOptionDao(optionDao);
            ctx.setFind(find);
            ctx.setLoggedUser(user);
        })) {
            RequestContext.require().setUriInfo(mockUriInfo(URI.create("http://localhost:8080/event/my?success=changed")));
            Response response = api.updateEventCollectionVariant(10, 7, 2);
            assertEquals(303, response.getStatus());
            verify(subDao).merge(sub);
            assertEquals(target, sub.getEvent());
        }
    }

    @Test
    void unregisterPendingShouldRemoveAndRedirect() throws Exception {
        EventApi api = new EventApi();

        EventDao eventDao = mock(EventDao.class);
        PlayerPendingSubscriptionDao pendingDao = mock(PlayerPendingSubscriptionDao.class);
        LoggedUser user = mock(LoggedUser.class);

        Event event = new Event();
        event.setId(2);

        PlayerPendingSubscription pending = new PlayerPendingSubscription();
        pending.setEvent(event);
        pending.setNrFfe("123456");
        pending.setCreationUser("u@test.com");

        when(eventDao.find(2)).thenReturn(event);
        when(user.getEmail()).thenReturn("u@test.com");
        when(pendingDao.findByEventAndNrffeAndCreationUser(event, "123456", "u@test.com")).thenReturn(pending);

        try (TestContext tc = TestContext.open(app -> {
            app.setCaches(new Caches());
        }, ctx -> {
            ctx.setEventDao(eventDao);
            ctx.setPlayerPendingSubscriptionDao(pendingDao);
            ctx.setLoggedUser(user);
        })) {
            RequestContext.require().setUriInfo(mockUriInfo(URI.create("http://localhost:8080/event/my")));

            Response response = api.unregisterPending(2, "123456");

            assertEquals(303, response.getStatus());
            assertEquals(URI.create("http://localhost:8080/event/my"), response.getLocation());
            verify(pendingDao).remove(pending);
        }
    }

    private static Config mockConfig() {
        Config config = mock(Config.class);
        when(config.getPendingQueueOffset()).thenReturn(0);
        when(config.getProperties()).thenReturn(new java.util.Properties());
        return config;
    }


}
