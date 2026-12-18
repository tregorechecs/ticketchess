package com.github.gcolin.registration;

import com.github.gcolin.auth.LoggedOnly;
import com.github.gcolin.platform.RequestContext;
import com.github.gcolin.platform.AppContext;
import com.github.gcolin.platform.plugin.OrgPlugins;
import com.github.gcolin.platform.plugin.PluginIds;
import com.github.gcolin.platform.plugin.RegistrationPlayerSource;
import com.github.gcolin.auth.RequireRole;
import com.github.gcolin.player.CustomPlayer;
import com.github.gcolin.event.Event;
import com.github.gcolin.event.EventOptionType;
import com.github.gcolin.event.EventType;
import com.github.gcolin.auth.RoleCode;
import com.github.gcolin.registration.PlayerPendingSubscription;
import com.github.gcolin.registration.PlayerSubscription;
import com.github.gcolin.platform.Transactional;
import com.github.gcolin.player.LuceneDb;
import com.github.gcolin.player.DisplayPlayer;
import com.github.gcolin.player.IPlayer;
import com.github.gcolin.player.Player;
import com.github.gcolin.registration.PlayerSubscriptionStatus;
import com.github.gcolin.platform.Caches;
import com.github.gcolin.player.Find;
import com.github.gcolin.auth.LoggedUser;
import com.github.gcolin.registration.RegisterService;
import com.github.gcolin.platform.ServiceUtils;
import com.github.gcolin.player.CustomPlayerDao;
import com.github.gcolin.event.EventDao;
import com.github.gcolin.registration.PlayerPendingSubscriptionDao;
import com.github.gcolin.registration.PlayerSubscriptionDao;
import com.github.gcolin.registration.PlayerSubscriptionOptionDao;
import com.github.gcolin.payment.PaymentMail;
import com.github.gcolin.platform.SendMail;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.Status;
import jakarta.ws.rs.core.UriInfo;
import java.io.IOException;
import java.net.URI;
import java.text.SimpleDateFormat;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.apache.lucene.queryparser.classic.ParseException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.github.gcolin.platform.MustacheHtml;

@Path("event/{id:\\d+}/register")
public class EventRegisterApi {

    private static final Logger logger = LoggerFactory.getLogger(EventRegisterApi.class);

    @GET
    @LoggedOnly
    public MustacheHtml register(@PathParam("id") Integer eventId, @QueryParam("query") String query) {
        Map<String, Object> model = new HashMap<String, Object>();
        Event event = RequestContext.require().eventDao().find(eventId);
        RequestContext.require().eventDao().fillSubscriptionLimits(event);
        model.put("event", event);
        String registrationClosedMessageKey = getRegistrationClosedMessageKey(event);
        model.put("registrationClosed", registrationClosedMessageKey != null);
        model.put("registrationClosedMessageKey", registrationClosedMessageKey);
        Set<String> subscriptionsRefs = new HashSet<>();
        List<PlayerSubscription> subscriptions = RequestContext.require().playerSubscriptionDao().findByEvent(event);
        for (PlayerSubscription sub : subscriptions) {
            if (sub.getStatus() != PlayerSubscriptionStatus.CANCELLED) {
                subscriptionsRefs.add(sub.getNrFfe());
            }
        }
        if (event.getEventCollection() != null && event.getEventCollection().getId() != null) {
            subscriptionsRefs.addAll(
                    RequestContext.require().playerSubscriptionDao().findActiveRefsByEventCollection(event.getEventCollection().getId()));
        }

        if (query != null && !query.isEmpty()) {
            List<Player> players;
            try {
                players = AppContext.get().luceneDb().searchJoueur(query, 20, null);
            } catch (ParseException | IOException e) {
                throw new WebApplicationException(e);
            }

            List<DisplayPlayer> playersFiltered = new ArrayList<>();
            for (Player player : players) {
                DisplayPlayer p = new DisplayPlayer(player);
                if (!subscriptionsRefs.contains(player.getNrffe())) {
                    p.setPriceCents(ServiceUtils.calculatePrice(player, event));
                    p.setRating(player, event.getEventType());
                    playersFiltered.add(p);
                }
            }
            playersFiltered.sort((p1, p2) -> {
                int nameCompare = p1.getName().compareTo(p2.getName());
                if (nameCompare != 0) {
                    return nameCompare;
                }
                return p1.getFirstname().compareTo(p2.getFirstname());
            });
            model.put("players", playersFiltered);
            model.put("query", query);
        } else if (query != null) {
            model.put("players", Collections.emptyList());
        }

        List<PlayerSubscription> userSubscriptions =
                RequestContext.require().playerSubscriptionDao().findByCreationUserWithEvents(RequestContext.require().loggedUser().getEmail());
        List<DisplayPlayer> favoritePlayers = new ArrayList<>();
        Set<String> ids = new HashSet<String>();
        ids.addAll(subscriptionsRefs);
        for (PlayerSubscription sub : userSubscriptions) {
            if (!sub.getEvent().getId().equals(eventId) && !ids.contains(sub.getNrFfe())) {
                IPlayer player = RequestContext.require().find().player(sub.getNrFfe(), null);
                ids.add(sub.getNrFfe());
                if (player != null) {
                    DisplayPlayer p = new DisplayPlayer(player);
                    p.setPriceCents(ServiceUtils.calculatePrice(player, event));
                    p.setRating(player, event.getEventType());
                    favoritePlayers.add(p);
                }
            }
            if (sub.getEvent().getId().equals(eventId)) {
                ids.add(sub.getNrFfe());
            }
        }

        String userEmail = RequestContext.require().loggedUser().getEmail();
        for (IPlayer extra : registrationPlayersFor(userEmail)) {
            if (extra == null || ids.contains(extra.getNrffe())) {
                continue;
            }
            DisplayPlayer p = new DisplayPlayer(extra);
            p.setPriceCents(ServiceUtils.calculatePrice(extra, event));
            if (extra instanceof CustomPlayer cp) {
                p.setRating(cp.getRating());
            } else {
                p.setRating(extra, event.getEventType());
            }
            ids.add(extra.getNrffe());
            favoritePlayers.add(p);
        }

        favoritePlayers.sort((p1, p2) -> {
            int nameCompare = p1.getName().compareTo(p2.getName());
            if (nameCompare != 0) {
                return nameCompare;
            }
            return p1.getFirstname().compareTo(p2.getFirstname());
        });
        model.put("favoritePlayers", favoritePlayers);

        return new MustacheHtml(model, "registration/register.mustache");
    }

    private static List<? extends IPlayer> registrationPlayersFor(String userEmail) {
        List<IPlayer> players = new ArrayList<>();
        try {
            for (RegistrationPlayerSource source :
                    AppContext.get().hookBus().registrationPlayerSources()) {
                List<? extends IPlayer> batch = source.playersFor(userEmail);
                if (batch != null) {
                    players.addAll(batch);
                }
            }
        } catch (IllegalStateException ignored) {
            // unit tests without AppContext
        }
        if (players.isEmpty() && OrgPlugins.isEnabled(PluginIds.CUSTOM_PLAYER)) {
            return RequestContext.require().customPlayerDao().findByCreationUser(userEmail);
        }
        return players;
    }

    private String getRegistrationClosedMessageKey(Event event) {
        if (event == null) {
            return null;
        }
        if (event.getEventCollection() != null
                && event.getEventCollection().getMaxSubscribe() != null
                && event.getEventCollection().getMaxSubscribe() > 0
                && event.getEventCollection().getNbSubscriptions() != null
                && event.getEventCollection().getNbSubscriptions() >= event.getEventCollection().getMaxSubscribe()) {
            return "event.collectionFull";
        }
        if (event.getMaxSubscriptions() != null && event.getMaxSubscriptions() > 0) {
            long currentSubscriptions = event.getSubscriptions() == null
                    ? 0
                    : event.getSubscriptions().stream()
                            .filter(sub -> sub.getStatus() != PlayerSubscriptionStatus.CANCELLED)
                            .count();
            if (currentSubscriptions >= event.getMaxSubscriptions()) {
                return "event.full";
            }
        }
        return null;
    }

    @POST
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    @LoggedOnly
    public Response registerSave(
            @PathParam("id") Integer eventId,
            @FormParam("nrffe") String nrffe,
            @FormParam("schoolId") Integer schoolId) {
        if (nrffe == null || nrffe.isBlank()) {
            throw new WebApplicationException("nrffe is required", Response.Status.BAD_REQUEST);
        }
        Event event = RequestContext.require().eventDao().find(eventId);
        Integer validatedSchoolId =
                com.github.gcolin.school.SchoolRegistrationSupport.requireValidSchoolId(event, schoolId);
        PlayerSubscription sub = RequestContext.require()
                .registerService()
                .registerPlayerToEvent(
                        eventId, nrffe, RequestContext.require().loggedUser().getEmail(), validatedSchoolId);
        AppContext.get().caches().getEvent().invalidateAll();
        AppContext.get().caches().getDebtCache().invalidateAll();
        if (sub == null) {
            PlayerPendingSubscription pending = RequestContext.require().playerPendingSubscriptionDao().findByEventAndNrffe(event, nrffe);
            if (pending == null) {
                throw new WebApplicationException(Status.CONFLICT);
            }

            URI uri = RequestContext.require().uriInfo().getBaseUriBuilder()
                    .path("event")
                    .path("my")
                    .queryParam("success", "pending")
                    .build();
            return Response.seeOther(uri).build();
        }
        if (sub.getStatus() == PlayerSubscriptionStatus.PAID) {
            URI uri = RequestContext.require().uriInfo().getBaseUriBuilder()
                    .path("event")
                    .path(sub.getEvent().getId().toString())
                    .queryParam("success", "register")
                    .build();
            return Response.seeOther(uri).build();
        } else {
            URI uri = RequestContext.require().uriInfo().getBaseUriBuilder()
                    .path("event")
                    .path("my")
                    .queryParam("success", "register")
                    .build();
            return Response.seeOther(uri).build();
        }
    }

    @GET
    @Path("{subId}")
    @RequireRole(RoleCode.ARBITRE)
    public MustacheHtml registeredit(@PathParam("id") Integer eventId, @PathParam("subId") Integer subId) {
        PlayerSubscription sub = RequestContext.require().playerSubscriptionDao().findWithEvent(subId);
        Map<String, Object> model = new HashMap<>();
        model.put("sub", sub);
        model.put("player", RequestContext.require().find().player(sub.getNrFfe(), null));
        model.put("options", RequestContext.require().playerSubscriptionOptionDao().findByPlayerSubscription(subId));
        if (sub.getStatus() != null) {
            model.put("status", sub.getStatus().name());
        }
        boolean scolaire = sub.getEvent() != null && sub.getEvent().getEventType() == EventType.SCOLAIRE;
        model.put("eventIsScolaire", scolaire);
        String schoolDepartment = "";
        String schoolType = "";
        if (scolaire && sub.getEvent().getId() != null) {
            schoolDepartment = nullToEmpty(RequestContext.require()
                    .eventOptionDao()
                    .findOptionValue(sub.getEvent().getId(), EventOptionType.SCHOOL_DEPARTMENT));
            schoolType = nullToEmpty(RequestContext.require()
                    .eventOptionDao()
                    .findOptionValue(sub.getEvent().getId(), EventOptionType.SCHOOL_TYPE));
        }
        model.put("schoolDepartmentValue", schoolDepartment);
        model.put("schoolTypeValue", schoolType);
        if (sub.getSchoolId() != null) {
            model.put("schoolIdValue", sub.getSchoolId());
            var school = RequestContext.require().schoolDao().find(sub.getSchoolId());
            if (school != null) {
                model.put("schoolLabel", school.displayLabel());
            } else {
                model.put("schoolLabel", "");
            }
        } else {
            model.put("schoolIdValue", "");
            model.put("schoolLabel", "");
        }
        return new MustacheHtml(model, "registration/subEdit.mustache");
    }

    @POST
    @Path("{subId}")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    @RequireRole(RoleCode.ARBITRE)
    @Transactional
    public Response registerEditSave(
            @FormParam("eventId") Integer eventId,
            @PathParam("id") Integer eventIdPath,
            @PathParam("subId") Integer subId,
            @FormParam("toRemove") String toRemove,
            @FormParam("creationUser") String creationUser,
            @FormParam("nrFFE") String nrFFE,
            @FormParam("status") String status,
            @FormParam("amountCents") Long amountCents,
            @FormParam("schoolId") Integer schoolId) {
        if (toRemove.equals("true")) {
            PlayerSubscription removed = RequestContext.require().playerSubscriptionDao().findWithEvent(subId);
            RequestContext.require().playerSubscriptionOptionDao().removeByPlayerSubscription(subId);
            RequestContext.require().playerSubscriptionDao().remove(subId);
            AppContext.get().caches().getEvent().invalidateAll();
            AppContext.get().caches().getDebtCache().invalidateAll();
            if (removed != null && removed.getEvent() != null) {
                RequestContext.require().registerService().promoteNextPendingSubscription(removed.getEvent());
            }
            URI uri = RequestContext.require().uriInfo().getBaseUriBuilder()
                    .path("event")
                    .path(eventId.toString())
                    .build();
            return Response.seeOther(uri).build();
        }
        PlayerSubscription prevSub = RequestContext.require().playerSubscriptionDao().find(subId);

        Event targetEvent = RequestContext.require().eventDao().find(eventId);
        Integer validatedSchoolId =
                com.github.gcolin.school.SchoolRegistrationSupport.requireValidSchoolId(targetEvent, schoolId);
        PlayerSubscription sub = new PlayerSubscription();
        sub.setId(subId);
        sub.setNrFfe(nrFFE);
        sub.setEvent(targetEvent);
        sub.setCreationUser(creationUser);
        sub.setStatus(PlayerSubscriptionStatus.valueOf(status));
        sub.setPayment(prevSub == null ? null : prevSub.getPayment());
        sub.setAmountCents(amountCents != null ? amountCents : (prevSub == null ? null : prevSub.getAmountCents()));
        sub.setAttendanceAt(prevSub == null ? null : prevSub.getAttendanceAt());
        sub.setSchoolId(validatedSchoolId != null
                ? validatedSchoolId
                : (prevSub == null ? null : prevSub.getSchoolId()));
        if (sub.getSchoolId() != null && nrFFE != null && !nrFFE.isBlank()) {
            RequestContext.require().licenceSchoolDao().upsert(nrFFE, sub.getSchoolId());
        }

        PlayerSubscription prevSubDetached = RequestContext.require().playerSubscriptionDao().detach(prevSub);
        RequestContext.require().playerSubscriptionDao().merge(sub);

        if (prevSubDetached != null
                && prevSubDetached.getStatus() == PlayerSubscriptionStatus.NOT_PAID
                && sub.getStatus() == PlayerSubscriptionStatus.PAID) {
            IPlayer player = RequestContext.require().find().player(sub.getNrFfe(), null);
            Event event = sub.getEvent();

            SimpleDateFormat sdf = new SimpleDateFormat("EEEE dd MMMM yyyy", Locale.FRANCE);
            PaymentMail registrationMail = new PaymentMail();
            registrationMail.setName(player.getFirstname() + " " + player.getName());
            double eventPrice = ServiceUtils.toEuros(ServiceUtils.calculatePrice(player, event));
            if (eventPrice > 0) {
                registrationMail.setAmount(eventPrice + " Euros");
            }
            registrationMail.setEvenDate(sdf.format(event.getStartDateAsDate()));
            registrationMail.setEventName(event.getName());
            registrationMail.setReference(sub.getCreationUser());

            try {
                AppContext.get().sendMail().send(registrationMail, sub.getCreationUser(), "Confirmation paiement " + event.getName());
            } catch (Exception e) {
                logger.error(
                        "[email={},player={},event={}] cannot send email. {}",
                        sub.getCreationUser(),
                        sub.getNrFfe(),
                        event.getId(),
                        e.toString());
            }
        }

        AppContext.get().caches().getEvent().invalidateAll();
        AppContext.get().caches().getDebtCache().invalidateAll();

        URI uri = RequestContext.require().uriInfo().getBaseUriBuilder()
                .path("event")
                .path(eventIdPath.toString())
                .build();
        return Response.seeOther(uri).build();
    }

    @POST
    @Path("{subId}/attendance")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    @RequireRole(RoleCode.ARBITRE)
    @Transactional
    public Response markAttendance(
            @PathParam("id") Integer eventId,
            @PathParam("subId") Integer subId,
            @FormParam("present") Boolean present) {
        PlayerSubscription sub = RequestContext.require().playerSubscriptionDao().findWithEvent(subId);
        if (sub == null || sub.getEvent() == null || !eventId.equals(sub.getEvent().getId())) {
            throw new WebApplicationException("PlayerSubscription not found", Status.NOT_FOUND);
        }
        boolean markPresent = present == null || present;
        sub.setAttendanceAt(markPresent ? LocalDateTime.now() : null);
        RequestContext.require().playerSubscriptionDao().merge(sub);
        AppContext.get().caches().getEvent().invalidateAll();

        URI uri = RequestContext.require().uriInfo().getBaseUriBuilder()
                .path("event")
                .path(eventId.toString())
                .build();
        return Response.seeOther(uri).build();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
