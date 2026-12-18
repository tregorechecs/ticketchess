package com.github.gcolin.event;

import com.github.gcolin.auth.RequireRole;
import com.github.gcolin.auth.RoleCode;
import com.github.gcolin.platform.Redirects;
import com.github.gcolin.platform.RequestContext;
import com.github.gcolin.platform.Transactional;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriBuilder;
import java.net.URI;

@Path("statistics")
public class StatisticsApi {

    @GET
    @RequireRole(value = RoleCode.TRESORIER, or = RoleCode.ARBITRE)
    @Transactional
    public Response page(@QueryParam("seasonId") Integer seasonId) {
        UriBuilder uriBuilder = RequestContext.require().uriInfo().getBaseUriBuilder().path("dashboard");
        if (seasonId != null) {
            uriBuilder.queryParam("seasonId", seasonId);
        }
        URI redirect = Redirects.toSameOriginRelative(uriBuilder.build());
        return Response.seeOther(redirect).build();
    }
}
