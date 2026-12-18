package com.github.gcolin.event;

import com.github.gcolin.auth.RequireRole;
import com.github.gcolin.auth.RoleCode;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.Response;

@Path("event/{id}/sharlychess")
public class EventSharlyChessApi {

    @GET
    @RequireRole(RoleCode.ARBITRE)
    public Response export(@PathParam("id") Integer eventId) throws Exception {
        return SharlyChessExport.exportEventOrCollection(eventId);
    }
}
