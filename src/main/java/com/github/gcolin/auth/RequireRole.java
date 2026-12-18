package com.github.gcolin.auth;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.METHOD})
public @interface RequireRole {
    RoleCode value();

    RoleCode[] or() default {};

    /** When {@code true}, only platform admins listed in {@code admins} are allowed (excludes org super-users and DB-granted roles). */
    boolean platformOnly() default false;
}
