package com.github.gcolin.platform;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.container.ContainerRequestContext;
import java.lang.annotation.Annotation;
import org.junit.jupiter.api.Test;

class RateLimitFilterTest {

    @Test
    void abortsAfterMaxAttemptsFromSameRemoteAddr() throws Exception {
        RateLimit limit = new RateLimit() {
            @Override
            public Class<? extends Annotation> annotationType() {
                return RateLimit.class;
            }

            @Override
            public int maxAttempts() {
                return 2;
            }

            @Override
            public int windowSeconds() {
                return 60;
            }
        };

        RateLimitFilter filter = new RateLimitFilter(limit);
        HttpServletRequest servletRequest = mock(HttpServletRequest.class);
        when(servletRequest.getRemoteAddr()).thenReturn("203.0.113.9");

        try (TestContext ignored = TestContext.openRequest(ctx -> ctx.setRequest(servletRequest))) {
            ContainerRequestContext first = mock(ContainerRequestContext.class);
            filter.filter(first);
            org.mockito.Mockito.verify(first, org.mockito.Mockito.never()).abortWith(org.mockito.ArgumentMatchers.any());

            ContainerRequestContext second = mock(ContainerRequestContext.class);
            filter.filter(second);
            org.mockito.Mockito.verify(second, org.mockito.Mockito.never()).abortWith(org.mockito.ArgumentMatchers.any());

            ContainerRequestContext third = mock(ContainerRequestContext.class);
            org.mockito.ArgumentCaptor<jakarta.ws.rs.core.Response> captor =
                    org.mockito.ArgumentCaptor.forClass(jakarta.ws.rs.core.Response.class);
            filter.filter(third);
            org.mockito.Mockito.verify(third).abortWith(captor.capture());
            assertEquals(429, captor.getValue().getStatus());
        }
    }

    @Test
    void featureFindsMethodAnnotation() throws Exception {
        class Sample {
            @RateLimit(maxAttempts = 1, windowSeconds = 10)
            public void limited() {}
        }
        var resourceInfo = mock(jakarta.ws.rs.container.ResourceInfo.class);
        when(resourceInfo.getResourceMethod()).thenReturn(Sample.class.getMethod("limited"));
        when(resourceInfo.getResourceClass()).thenReturn((Class) Sample.class);
        RateLimit found = RateLimitFeature.findRateLimit(resourceInfo);
        assertEquals(1, found.maxAttempts());
        assertEquals(10, found.windowSeconds());
        assertNull(RateLimitFeature.findRateLimit(mock(jakarta.ws.rs.container.ResourceInfo.class)));
    }
}
