package com.github.gcolin.event;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.github.gcolin.platform.ApiTestBase;
import com.github.gcolin.platform.TestContext;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriBuilder;
import jakarta.ws.rs.core.UriInfo;
import java.net.URI;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class StatisticsApiTest extends ApiTestBase {

    @Test
    void pageShouldRedirectToDashboard() throws Exception {
        StatisticsApi api = new StatisticsApi();
        UriInfo uriInfo = mock(UriInfo.class);
        UriBuilder builder = mock(UriBuilder.class);
        when(uriInfo.getBaseUriBuilder()).thenReturn(builder);
        when(builder.path("dashboard")).thenReturn(builder);
        when(builder.build()).thenReturn(URI.create("http://localhost/dashboard"));

        try (TestContext tc = TestContext.openRequest(ctx -> ctx.setUriInfo(uriInfo))) {
            Response response = api.page(null);
            assertEquals(Response.Status.SEE_OTHER.getStatusCode(), response.getStatus());
            assertEquals(URI.create("/dashboard"), response.getLocation());
        }
    }

    @Test
    void pageShouldPreserveSeasonIdOnRedirect() throws Exception {
        StatisticsApi api = new StatisticsApi();
        UriInfo uriInfo = mock(UriInfo.class);
        UriBuilder builder = mock(UriBuilder.class);
        when(uriInfo.getBaseUriBuilder()).thenReturn(builder);
        when(builder.path("dashboard")).thenReturn(builder);
        when(builder.queryParam("seasonId", 3)).thenReturn(builder);
        when(builder.build()).thenReturn(URI.create("http://localhost/dashboard?seasonId=3"));

        try (TestContext tc = TestContext.openRequest(ctx -> ctx.setUriInfo(uriInfo))) {
            Response response = api.page(3);
            assertEquals(Response.Status.SEE_OTHER.getStatusCode(), response.getStatus());
            assertEquals(URI.create("/dashboard?seasonId=3"), response.getLocation());
        }
    }
}
