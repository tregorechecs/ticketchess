package com.github.gcolin.desk;

import com.github.gcolin.auth.AuthTokens;
import com.github.gcolin.auth.RequireRole;
import com.github.gcolin.platform.RequestContext;
import com.github.gcolin.platform.AppContext;
import com.github.gcolin.event.Event;
import com.github.gcolin.auth.RoleCode;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.github.gcolin.platform.MustacheHtml;

@Path("event/{id:\\d+}/desk")
@RequireRole(RoleCode.ARBITRE)
public class EventDeskApi {

    @GET
    public MustacheHtml show(@PathParam("id") Integer eventId) {
        Event event = RequestContext.require().eventDao().find(eventId);
        if (event == null) {
            throw new WebApplicationException("Event not found", Response.Status.NOT_FOUND);
        }
        List<EventDeskEventDto> events = AppContext.get().eventDeskService().collectionSnapshots(eventId);
        List<Integer> eventIds = events.stream().map(EventDeskEventDto::getId).toList();
        String deskTicket = AuthTokens.issue(
                RequestContext.require().loggedUser().getEmail(),
                RequestContext.require().loggedUser().getEmail(),
                AuthTokens.TYP_DESK,
                AuthTokens.DEFAULT_DESK_TTL_MS,
                Map.of(
                        "eventId", eventId,
                        "eventIds", eventIds,
                        "scope", AuthTokens.TYP_DESK));
        Map<String, Object> model = new HashMap<>();
        model.put("event", event);
        model.put("eventsJson", EventDeskJson.toJson(events));
        model.put("hasCollection", events.size() > 1);
        model.put("deskTicket", deskTicket);
        return new MustacheHtml(model, "desk/eventDesk.mustache");
    }
}
