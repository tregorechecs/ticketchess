package com.github.gcolin.platform;

import com.github.gcolin.auth.RequireRole;
import com.github.gcolin.auth.RoleCode;
import com.github.gcolin.club.SeasonScope;
import com.github.gcolin.event.Event;
import com.github.gcolin.player.DisplayPlayer;
import com.github.gcolin.player.IPlayer;
import com.github.gcolin.registration.PlayerPendingSubscription;
import com.github.gcolin.registration.PlayerSubscription;
import com.github.gcolin.registration.PlayerSubscriptionStatus;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriBuilder;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Path("dashboard")
public class DashboardApi {

    @GET
    @RequireRole(value = RoleCode.TRESORIER, or = RoleCode.ARBITRE)
    @Transactional
    public MustacheHtml page(
            @QueryParam("seasonId") Integer seasonId, @QueryParam("success") String success) {
        Map<String, Object> model = new HashMap<>();
        SeasonScope scope = RequestContext.require().clubSeasonFilter().resolve(seasonId);
        RequestContext.require().clubSeasonFilter().addToModel(model, seasonId);
        if (success != null && !success.isBlank()) {
            model.put("success", success);
        }

        List<PlayerSubscription> subsWithoutPayment = RequestContext.require()
                .playerSubscriptionDao()
                .findWithoutPaymentWithEvent(PlayerSubscriptionStatus.PAID, scope);
        List<PlayerSubscription> cancelledSubs =
                RequestContext.require().playerSubscriptionDao().findCancelledWithEvent(scope);
        List<PlayerSubscription> notPaidSubs =
                RequestContext.require().playerSubscriptionDao().findNotPaidWithEvent(scope);
        fillPlayers(subsWithoutPayment);
        fillPlayers(cancelledSubs);
        fillPlayers(notPaidSubs);
        model.put("subsWithoutPayment", subsWithoutPayment);
        model.put("cancelledSubs", cancelledSubs);
        model.put("notPaidSubs", notPaidSubs);

        List<Event> closestEvents = RequestContext.require().eventDao().findClosestEvents(5, scope);
        model.put("closestEvents", closestEvents);
        model.put("totalPayments", RequestContext.require().paymentDao().sumAllPayments(scope));
        model.put("unpaidPlayerSubscriptions", calculateUnpaidSubscriptionsTotal(notPaidSubs));

        model.put("pendingRows", buildPendingRows(scope));

        return new MustacheHtml(model, "platform/dashboard.mustache");
    }

    @POST
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    @RequireRole(value = RoleCode.TRESORIER, or = RoleCode.ARBITRE)
    @Transactional
    public Response deletePending(
            @FormParam("deletePendingId") Integer deletePendingId, @FormParam("seasonId") Integer seasonId) {
        if (deletePendingId != null) {
            PlayerPendingSubscription pending =
                    RequestContext.require().playerPendingSubscriptionDao().find(deletePendingId);
            if (pending != null) {
                RequestContext.require().playerPendingSubscriptionDao().remove(pending);
                AppContext.get().caches().getEvent().invalidateAll();
                AppContext.get().caches().getAllEvents().invalidateAll();
                AppContext.get().caches().getDebtCache().invalidateAll();
            }
        }
        UriBuilder uriBuilder = RequestContext.require().uriInfo().getBaseUriBuilder().path("dashboard");
        if (seasonId != null) {
            uriBuilder.queryParam("seasonId", seasonId);
        }
        URI redirect = Redirects.toSameOriginRelative(uriBuilder.build());
        return Response.seeOther(redirect).build();
    }

    private List<Map<String, Object>> buildPendingRows(SeasonScope scope) {
        List<Map<String, Object>> pendingRows = new ArrayList<>();
        for (PlayerPendingSubscription pendingSubscription :
                RequestContext.require().playerPendingSubscriptionDao().findAllWithEvent(scope)) {
            IPlayer player = resolvePlayer(pendingSubscription.getNrFfe());
            Map<String, Object> row = new HashMap<>();
            row.put("id", pendingSubscription.getId());
            String lastname = player == null ? "" : nullToEmpty(player.getName());
            String firstname = player == null ? "" : nullToEmpty(player.getFirstname());
            row.put("playerName", (lastname + " " + firstname).trim());
            row.put("eventId", pendingSubscription.getEvent().getId());
            row.put("eventName", pendingSubscription.getEvent().getName());
            pendingRows.add(row);
        }
        return pendingRows;
    }

    private long calculateUnpaidSubscriptionsTotal(List<PlayerSubscription> unpaidSubscriptions) {
        long totalCents = 0;
        for (PlayerSubscription subscription : unpaidSubscriptions) {
            if (subscription.getNrFfe() != null && subscription.getEvent() != null) {
                try {
                    IPlayer player = RequestContext.require()
                            .find()
                            .player(subscription.getNrFfe(), subscription.getEvent().getEventType());
                    if (player != null) {
                        totalCents += ServiceUtils.calculatePrice(player, subscription.getEvent());
                    }
                } catch (Exception e) {
                    // Ignore if player not found
                }
            }
        }
        return totalCents;
    }

    private void fillPlayers(List<PlayerSubscription> subs) {
        for (PlayerSubscription sub : subs) {
            IPlayer player = RequestContext.require().find().player(sub.getNrFfe(), null);
            if (player != null) {
                sub.setDisplayPlayer(new DisplayPlayer(player));
            }
        }
    }

    private IPlayer resolvePlayer(String nrFfe) {
        if (nrFfe == null || nrFfe.isBlank()) {
            return null;
        }
        return RequestContext.require().find().player(nrFfe.trim(), null);
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
