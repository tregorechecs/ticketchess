package com.github.gcolin.platform;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import static org.mockito.Mockito.verify;

import com.github.gcolin.club.ClubSeasonFilter;
import com.github.gcolin.club.SeasonScope;
import com.github.gcolin.event.Event;
import com.github.gcolin.event.EventDao;
import com.github.gcolin.payment.PaymentDao;
import com.github.gcolin.player.Find;
import com.github.gcolin.player.Player;
import com.github.gcolin.registration.PlayerPendingSubscription;
import com.github.gcolin.registration.PlayerPendingSubscriptionDao;
import com.github.gcolin.registration.PlayerSubscription;
import com.github.gcolin.registration.PlayerSubscriptionDao;
import com.github.gcolin.registration.PlayerSubscriptionStatus;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriBuilder;
import jakarta.ws.rs.core.UriInfo;
import java.net.URI;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DashboardApiTest extends ApiTestBase {

    @Test
    void pageShouldBuildDashboardWithSubscriptions() throws Exception {
        DashboardApi api = new DashboardApi();
        PlayerSubscriptionDao dao = mock(PlayerSubscriptionDao.class);
        EventDao eventDao = mock(EventDao.class);
        PaymentDao paymentDao = mock(PaymentDao.class);
        PlayerPendingSubscriptionDao pendingDao = mock(PlayerPendingSubscriptionDao.class);
        Find find = mock(Find.class);

        PlayerSubscription sub = new PlayerSubscription();
        sub.setNrFfe("FFE123");

        when(dao.findWithoutPaymentWithEvent(eq(PlayerSubscriptionStatus.PAID), any(SeasonScope.class)))
                .thenReturn(List.of(sub));
        when(dao.findCancelledWithEvent(any(SeasonScope.class))).thenReturn(List.of());
        when(dao.findNotPaidWithEvent(any(SeasonScope.class))).thenReturn(List.of());
        when(eventDao.findClosestEvents(eq(5), any(SeasonScope.class))).thenReturn(List.of());
        when(paymentDao.sumAllPayments(any(SeasonScope.class))).thenReturn(1000L);
        when(pendingDao.findAllWithEvent(any(SeasonScope.class))).thenReturn(List.of());

        ClubSeasonFilter clubSeasonFilter = mockClubSeasonFilter();

        try (TestContext tc = TestContext.openRequest(ctx -> {
            ctx.setPlayerSubscriptionDao(dao);
            ctx.setEventDao(eventDao);
            ctx.setPaymentDao(paymentDao);
            ctx.setPlayerPendingSubscriptionDao(pendingDao);
            ctx.setFind(find);
            ctx.setClubSeasonFilter(clubSeasonFilter);
        })) {

            MustacheHtml html = api.page(null, null);

            assertEquals("platform/dashboard.mustache", html.getTemplate());
            Map<String, Object> model = html.getModel();
            assertEquals(1, ((List<?>) model.get("subsWithoutPayment")).size());
            assertEquals(0, ((List<?>) model.get("cancelledSubs")).size());
            assertEquals(0, ((List<?>) model.get("notPaidSubs")).size());
            assertEquals(1000L, model.get("totalPayments"));
            assertEquals(0, ((List<?>) model.get("pendingRows")).size());
            assertEquals(0, ((List<?>) model.get("closestEvents")).size());
        }
    }

    @Test
    void pageWithMultipleSubscriptionsShouldReturnAllLists() throws Exception {
        DashboardApi api = new DashboardApi();
        PlayerSubscriptionDao dao = mock(PlayerSubscriptionDao.class);
        EventDao eventDao = mock(EventDao.class);
        PaymentDao paymentDao = mock(PaymentDao.class);
        PlayerPendingSubscriptionDao pendingDao = mock(PlayerPendingSubscriptionDao.class);
        Find find = mock(Find.class);

        PlayerSubscription sub1 = new PlayerSubscription();
        sub1.setNrFfe("FFE1");

        PlayerSubscription sub2 = new PlayerSubscription();
        sub2.setNrFfe("FFE2");

        PlayerSubscription sub3 = new PlayerSubscription();
        sub3.setNrFfe("FFE3");

        when(dao.findWithoutPaymentWithEvent(eq(PlayerSubscriptionStatus.PAID), any(SeasonScope.class)))
                .thenReturn(List.of(sub1));
        when(dao.findCancelledWithEvent(any(SeasonScope.class))).thenReturn(List.of(sub2));
        when(dao.findNotPaidWithEvent(any(SeasonScope.class))).thenReturn(List.of(sub3));
        when(eventDao.findClosestEvents(eq(5), any(SeasonScope.class))).thenReturn(List.of());
        when(paymentDao.sumAllPayments(any(SeasonScope.class))).thenReturn(0L);
        when(pendingDao.findAllWithEvent(any(SeasonScope.class))).thenReturn(List.of());

        ClubSeasonFilter clubSeasonFilter = mockClubSeasonFilter();

        try (TestContext tc = TestContext.openRequest(ctx -> {
            ctx.setPlayerSubscriptionDao(dao);
            ctx.setEventDao(eventDao);
            ctx.setPaymentDao(paymentDao);
            ctx.setPlayerPendingSubscriptionDao(pendingDao);
            ctx.setFind(find);
            ctx.setClubSeasonFilter(clubSeasonFilter);
        })) {

            MustacheHtml html = api.page(null, null);

            Map<String, Object> model = html.getModel();
            assertEquals(1, ((List<?>) model.get("subsWithoutPayment")).size());
            assertEquals(1, ((List<?>) model.get("cancelledSubs")).size());
            assertEquals(1, ((List<?>) model.get("notPaidSubs")).size());
        }
    }

    @Test
    void pageShouldExposePendingQueuePlayers() throws Exception {
        DashboardApi api = new DashboardApi();
        PlayerSubscriptionDao dao = mock(PlayerSubscriptionDao.class);
        EventDao eventDao = mock(EventDao.class);
        PaymentDao paymentDao = mock(PaymentDao.class);
        PlayerPendingSubscriptionDao pendingDao = mock(PlayerPendingSubscriptionDao.class);
        Find find = mock(Find.class);

        Event event = new Event();
        event.setId(42);
        event.setName("Open de Paris");

        PlayerPendingSubscription pending = new PlayerPendingSubscription();
        pending.setId(99);
        pending.setNrFfe("LIC999");
        pending.setEvent(event);

        Player player = new Player();
        player.setName("Dupont");
        player.setFirstname("Alice");

        when(dao.findWithoutPaymentWithEvent(eq(PlayerSubscriptionStatus.PAID), any(SeasonScope.class)))
                .thenReturn(List.of());
        when(dao.findCancelledWithEvent(any(SeasonScope.class))).thenReturn(List.of());
        when(dao.findNotPaidWithEvent(any(SeasonScope.class))).thenReturn(List.of());
        when(eventDao.findClosestEvents(eq(5), any(SeasonScope.class))).thenReturn(List.of());
        when(paymentDao.sumAllPayments(any(SeasonScope.class))).thenReturn(0L);
        when(pendingDao.findAllWithEvent(any(SeasonScope.class))).thenReturn(List.of(pending));
        when(find.player("LIC999", null)).thenReturn(player);

        try (TestContext tc = TestContext.openRequest(ctx -> {
            ctx.setPlayerSubscriptionDao(dao);
            ctx.setEventDao(eventDao);
            ctx.setPaymentDao(paymentDao);
            ctx.setPlayerPendingSubscriptionDao(pendingDao);
            ctx.setFind(find);
            ctx.setClubSeasonFilter(mockClubSeasonFilter());
        })) {
            MustacheHtml html = api.page(null, null);
            Map<?, ?> row = (Map<?, ?>) ((List<?>) html.getModel().get("pendingRows")).get(0);
            assertEquals(99, row.get("id"));
            assertEquals("Dupont Alice", row.get("playerName"));
            assertEquals(42, row.get("eventId"));
            assertEquals("Open de Paris", row.get("eventName"));
        }
    }

    @Test
    void deletePendingShouldRemoveAndRedirect() throws Exception {
        DashboardApi api = new DashboardApi();
        PlayerPendingSubscriptionDao pendingDao = mock(PlayerPendingSubscriptionDao.class);
        PlayerPendingSubscription pending = new PlayerPendingSubscription();
        pending.setId(7);
        when(pendingDao.find(7)).thenReturn(pending);

        UriInfo uriInfo = mock(UriInfo.class);
        UriBuilder builder = mock(UriBuilder.class);
        when(uriInfo.getBaseUriBuilder()).thenReturn(builder);
        when(builder.path("dashboard")).thenReturn(builder);
        when(builder.build()).thenReturn(URI.create("http://localhost/dashboard"));

        try (TestContext tc = TestContext.open(app -> app.setCaches(new Caches()), ctx -> {
            ctx.setPlayerPendingSubscriptionDao(pendingDao);
            ctx.setUriInfo(uriInfo);
        })) {
            Response response = api.deletePending(7, null);
            assertEquals(303, response.getStatus());
            verify(pendingDao).remove(pending);
        }
    }
}
