package com.github.gcolin.event;

import com.github.gcolin.auth.RequireRole;
import com.github.gcolin.auth.RoleCode;
import com.github.gcolin.platform.RequestContext;
import com.github.gcolin.player.IPlayer;
import com.github.gcolin.registration.PlayerSubscription;
import com.github.gcolin.platform.MustacheHtml;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.net.URI;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Path("eventcollection/{id:\\d+}/mail")
@RequireRole(RoleCode.ARBITRE)
public class EventCollectionMailApi {

    private static final Logger logger = LoggerFactory.getLogger(EventCollectionMailApi.class);

    @GET
    public MustacheHtml showForm(@PathParam("id") Integer id, @QueryParam("sent") Integer sent) {
        EventCollection eventCollection = RequestContext.require().eventCollectionDao().find(id);
        if (eventCollection == null) {
            throw new NotFoundException();
        }
        Map<String, Object> model = new HashMap<>();
        model.put("eventCollection", eventCollection);
        if (sent != null) {
            model.put("sent", sent);
        }
        return new MustacheHtml(model, "event/eventcollectionMail.mustache");
    }

    @POST
    @Path("preview")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    @Produces(MediaType.TEXT_HTML)
    public Response preview(
            @PathParam("id") Integer id, @FormParam("body") String body, @FormParam("bcc") boolean bcc) {
        EventCollection eventCollection = RequestContext.require().eventCollectionDao().find(id);
        if (eventCollection == null) {
            throw new NotFoundException();
        }
        return SubscriptionBroadcastMail.preview(
                eventCollection.getName(), body, bcc, "eventCollection", id);
    }

    @POST
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response sendMails(
            @PathParam("id") Integer id,
            @FormParam("subject") String subject,
            @FormParam("body") String body,
            @FormParam("subscriptionStatus") String subscriptionStatus,
            @FormParam("minElo") Integer minElo,
            @FormParam("maxElo") Integer maxElo,
            @FormParam("sendAsBcc") String sendAsBcc) {
        EventCollection eventCollection = RequestContext.require().eventCollectionDao().find(id);
        if (eventCollection == null) {
            throw new NotFoundException();
        }
        List<PlayerSubscription> subscriptions =
                RequestContext.require().playerSubscriptionDao().findByEventCollection(id);

        boolean bcc = "true".equals(sendAsBcc);
        int sent = SubscriptionBroadcastMail.send(
                eventCollection.getName(),
                subscriptions,
                body,
                subject,
                subscriptionStatus,
                sub -> eloMatches(sub, minElo, maxElo),
                bcc,
                false,
                "eventCollection",
                id);

        URI location = RequestContext.require().uriInfo().getBaseUriBuilder()
                .path("eventcollection/{id}/mail")
                .queryParam("sent", sent)
                .build(id);
        return Response.seeOther(location).build();
    }

    private boolean eloMatches(PlayerSubscription sub, Integer minElo, Integer maxElo) {
        if (minElo == null && maxElo == null) {
            return true;
        }
        try {
            IPlayer player = RequestContext.require().find().player(sub.getNrFfe(), null);
            if (player == null) {
                return minElo == null;
            }
            String ratingStr = player.getRating();
            if (ratingStr == null || ratingStr.isEmpty()) {
                return minElo == null;
            }
            int elo = Integer.parseInt(ratingStr.replaceAll("[^0-9]", ""));
            if (minElo != null && elo < minElo) {
                return false;
            }
            if (maxElo != null && elo > maxElo) {
                return false;
            }
            return true;
        } catch (Exception e) {
            logger.debug("Could not determine ELO for player {}: {}", sub.getNrFfe(), e.getMessage());
            return minElo == null;
        }
    }
}
