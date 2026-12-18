package com.github.gcolin.event;

import com.github.gcolin.auth.RequireRole;
import com.github.gcolin.auth.RoleCode;
import com.github.gcolin.platform.RequestContext;
import com.github.gcolin.player.DisplayPlayer;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.StreamingOutput;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Path("event/{id}/papi")
public class EventPapiApi {

    private static final Logger logger = LoggerFactory.getLogger(EventPapiApi.class);

    @GET
    @RequireRole(RoleCode.ARBITRE)
    public Response papi(@PathParam("id") Integer eventId) {
        EventCache cache = RequestContext.require().eventDao().buildCache(eventId);
        List<DisplayPlayer> players = new FfePapiPublishService().activePlayers(cache);

        File file;
        try {
            file = RequestContext.require().papiService().generatePapiFile(cache.event, players);
        } catch (IOException e) {
            logger.error(e.toString(), e);
            throw new WebApplicationException(e);
        }

        String filename = cache.event.getName().replaceAll("[^a-zA-Z0-9]", "_") + ".papi";

        StreamingOutput stream = output -> {
            try (InputStream in = new FileInputStream(file)) {
                in.transferTo(output);
            } finally {
                file.delete();
            }
        };

        return Response.ok(stream)
                .type("application/x-msaccess")
                .header("Content-Disposition", "attachment; filename=\"" + filename + "\"")
                .build();
    }

    @POST
    @Path("upload")
    @RequireRole(RoleCode.ARBITRE)
    @Produces(MediaType.TEXT_PLAIN)
    public Response uploadToFfe(@PathParam("id") Integer eventId) {
        return new FfePapiPublishService().uploadToFfeResponse(eventId);
    }
}
