package com.github.gcolin.auth;

import com.github.gcolin.platform.MustacheHtml;
import com.github.gcolin.platform.RequestContext;
import jakarta.annotation.Priority;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.Provider;
import java.io.IOException;
import java.util.Collections;

@Provider
@LoggedOnly
@Priority(Priorities.AUTHORIZATION)
public class LoggedOnlyFilter implements ContainerRequestFilter {

    @Override
    public void filter(ContainerRequestContext requestContext) throws IOException {
        var user = RequestContext.require().loggedUser();

        if (user == null || user.getEmail() == null) {
            // Explicit HTML type: clients that send Accept: application/json (e.g. school search)
            // otherwise get a 500 (no MessageBodyWriter for MustacheHtml as JSON).
            requestContext.abortWith(Response.status(Response.Status.UNAUTHORIZED)
                    .type(MediaType.TEXT_HTML_TYPE.withCharset("UTF-8"))
                    .entity(new MustacheHtml(Collections.emptyMap(), "auth/notlogged.mustache"))
                    .build());
        }
    }
}
