package com.github.gcolin.platform;

import jakarta.ws.rs.container.DynamicFeature;
import jakarta.ws.rs.container.ResourceInfo;
import jakarta.ws.rs.core.FeatureContext;
import jakarta.ws.rs.ext.Provider;
import java.lang.reflect.Method;

/** Registers a {@link RateLimitFilter} on every resource method annotated with {@link RateLimit}. */
@Provider
public class RateLimitFeature implements DynamicFeature {

    @Override
    public void configure(ResourceInfo resourceInfo, FeatureContext context) {
        RateLimit rateLimit = findRateLimit(resourceInfo);
        if (rateLimit != null) {
            context.register(new RateLimitFilter(rateLimit));
        }
    }

    static RateLimit findRateLimit(ResourceInfo resourceInfo) {
        Method method = resourceInfo.getResourceMethod();
        if (method != null) {
            RateLimit methodAnnotation = method.getAnnotation(RateLimit.class);
            if (methodAnnotation != null) {
                return methodAnnotation;
            }
        }
        Class<?> resourceClass = resourceInfo.getResourceClass();
        return resourceClass == null ? null : resourceClass.getAnnotation(RateLimit.class);
    }
}
