package com.github.gcolin.event;

import com.github.gcolin.auth.RequireRole;
import com.github.gcolin.auth.RoleCode;
import com.github.gcolin.platform.RequestContext;
import com.github.gcolin.player.IPlayer;
import com.github.gcolin.registration.PlayerSubscription;
import com.github.gcolin.registration.PlayerSubscriptionStatus;
import com.github.gcolin.platform.MustacheHtml;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Path("event/{id:\\d+}/mail")
@RequireRole(RoleCode.ARBITRE)
public class EventMailApi {

    private static final Logger logger = LoggerFactory.getLogger(EventMailApi.class);

    @GET
    public MustacheHtml showForm(@PathParam("id") Integer eventId, @QueryParam("sent") Integer sent) {
        Event event = RequestContext.require().eventDao().find(eventId);
        Map<String, Object> model = new HashMap<>();
        model.put("event", event);
        model.put("recipients", buildRecipients(event));
        if (sent != null) {
            model.put("sent", sent);
        }
        return new MustacheHtml(model, "event/eventMail.mustache");
    }

    @POST
    @Path("preview")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    @Produces(MediaType.TEXT_HTML)
    public Response preview(
            @PathParam("id") Integer eventId, @FormParam("body") String body, @FormParam("bcc") boolean bcc) {
        Event event = RequestContext.require().eventDao().find(eventId);
        return SubscriptionBroadcastMail.preview(event.getName(), body, bcc, "event", eventId);
    }

    @POST
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response sendMails(
            @PathParam("id") Integer eventId,
            @FormParam("subject") String subject,
            @FormParam("body") String body,
            @FormParam("subscriptionStatus") String subscriptionStatus,
            @FormParam("sendAsBcc") String sendAsBcc,
            @FormParam("sendInBatches") String sendInBatches,
            @FormParam("recipientFilterEnabled") String recipientFilterEnabled,
            @FormParam("selectedSubscriptions") List<Integer> selectedSubscriptions) {
        Event event = RequestContext.require().eventDao().find(eventId);
        List<PlayerSubscription> subscriptions = RequestContext.require().playerSubscriptionDao().findByEvent(event);
        boolean useRecipientFilter = "true".equals(recipientFilterEnabled);
        Set<Integer> selectedSubscriptionIds = toIdSet(selectedSubscriptions);
        boolean batched = "true".equals(sendInBatches);
        boolean bcc = batched || "true".equals(sendAsBcc);

        int sent = SubscriptionBroadcastMail.send(
                event.getName(),
                subscriptions,
                body,
                subject,
                subscriptionStatus,
                sub -> selectedMatches(sub, useRecipientFilter, selectedSubscriptionIds),
                bcc,
                batched,
                "event",
                eventId);

        URI location = RequestContext.require().uriInfo().getBaseUriBuilder()
                .path("event/{id}/mail")
                .queryParam("sent", sent)
                .build(eventId);
        return Response.seeOther(location).build();
    }

    private boolean selectedMatches(
            PlayerSubscription sub, boolean useRecipientFilter, Set<Integer> selectedSubscriptionIds) {
        if (!useRecipientFilter) {
            return true;
        }
        return selectedSubscriptionIds.contains(sub.getId());
    }

    private Set<Integer> toIdSet(List<Integer> selectedSubscriptions) {
        if (selectedSubscriptions == null || selectedSubscriptions.isEmpty()) {
            return Collections.emptySet();
        }
        return new HashSet<>(selectedSubscriptions);
    }

    private List<MailRecipient> buildRecipients(Event event) {
        if (RequestContext.require().playerSubscriptionDao() == null) {
            return Collections.emptyList();
        }
        List<PlayerSubscription> subscriptions = RequestContext.require().playerSubscriptionDao().findByEvent(event);
        List<MailRecipient> recipients = new ArrayList<>();
        for (PlayerSubscription sub : subscriptions) {
            if (!SubscriptionBroadcastMail.isValidCreationUser(sub)
                    || sub.getStatus() == PlayerSubscriptionStatus.CANCELLED) {
                continue;
            }
            IPlayer player = null;
            try {
                player = RequestContext.require().find().player(sub.getNrFfe(), null);
            } catch (Exception e) {
                logger.debug("Could not load player {} for mail recipients: {}", sub.getNrFfe(), e.getMessage());
            }
            String lastname = player != null && player.getName() != null ? player.getName() : "";
            String firstname = player != null && player.getFirstname() != null ? player.getFirstname() : "";
            recipients.add(new MailRecipient(sub.getId(), lastname, firstname, sub.getCreationUser(), sub.getStatus()));
        }
        recipients.sort((a, b) -> {
            int nameCompare = a.getLastname().compareToIgnoreCase(b.getLastname());
            if (nameCompare != 0) {
                return nameCompare;
            }
            return a.getFirstname().compareToIgnoreCase(b.getFirstname());
        });
        return recipients;
    }

    public static class MailRecipient {

        private final Integer id;
        private final String lastname;
        private final String firstname;
        private final String email;
        private final PlayerSubscriptionStatus status;

        public MailRecipient(
                Integer id, String lastname, String firstname, String email, PlayerSubscriptionStatus status) {
            this.id = id;
            this.lastname = lastname;
            this.firstname = firstname;
            this.email = email;
            this.status = status;
        }

        public Integer getId() {
            return id;
        }

        public String getLastname() {
            return lastname;
        }

        public String getFirstname() {
            return firstname;
        }

        public String getEmail() {
            return email;
        }

        public PlayerSubscriptionStatus getStatus() {
            return status;
        }
    }
}
