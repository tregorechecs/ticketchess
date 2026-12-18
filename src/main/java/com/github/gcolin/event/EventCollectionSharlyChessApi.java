package com.github.gcolin.event;

import com.github.gcolin.auth.RequireRole;
import com.github.gcolin.auth.RoleCode;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.Response;

@Path("eventcollection/{id}/sharlychess")
public class EventCollectionSharlyChessApi {

    @GET
    @RequireRole(RoleCode.ARBITRE)
    public Response export(@PathParam("id") Integer collectionId) throws Exception {
        return SharlyChessExport.exportCollection(collectionId);
    }
}
