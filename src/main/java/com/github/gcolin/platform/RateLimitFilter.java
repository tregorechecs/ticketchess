package com.github.gcolin.platform;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import jakarta.annotation.Priority;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Rejects requests with HTTP 429 when the client IP exceeds {@link RateLimit} attempts in the window.
 * Instantiated per annotated method by {@link RateLimitFeature} (no HK2 injection).
 */
@Priority(Priorities.AUTHENTICATION)
public class RateLimitFilter implements ContainerRequestFilter {

    private static final Cache<String, List<Long>> ATTEMPTS_BY_KEY = Caffeine.newBuilder()
            .maximumSize(10_000)
            .expireAfterAccess(10, TimeUnit.MINUTES)
            .build();

    private final RateLimit rateLimit;

    public RateLimitFilter(RateLimit rateLimit) {
        this.rateLimit = rateLimit;
    }

    @Override
    public void filter(ContainerRequestContext requestContext) throws IOException {
        if (rateLimit == null) {
            return;
        }

        String clientIp = getClientIp();
        String key = rateLimit.maxAttempts() + "|" + rateLimit.windowSeconds() + "|" + clientIp;
        int maxAttempts = rateLimit.maxAttempts();
        long windowMs = rateLimit.windowSeconds() * 1000L;
        long now = System.currentTimeMillis();

        List<Long> attempts = ATTEMPTS_BY_KEY.get(key, k -> new ArrayList<>());
        synchronized (attempts) {
            attempts.removeIf(timestamp -> (now - timestamp) > windowMs);
            if (attempts.size() >= maxAttempts) {
                requestContext.abortWith(Response.status(Response.Status.TOO_MANY_REQUESTS)
                        .type(MediaType.TEXT_PLAIN)
                        .entity("Too many failed attempts. Please try again later.")
                        .build());
                return;
            }
            attempts.add(now);
        }
    }

    private static String getClientIp() {
        RequestContext requestScope = RequestContext.current();
        HttpServletRequest servletRequest = requestScope == null ? null : requestScope.request();
        if (servletRequest != null) {
            String remoteAddr = servletRequest.getRemoteAddr();
            if (remoteAddr != null && !remoteAddr.isBlank()) {
                return remoteAddr;
            }
        }
        return "unknown";
    }
}
