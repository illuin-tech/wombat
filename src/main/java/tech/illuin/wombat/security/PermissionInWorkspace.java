package tech.illuin.wombat.security;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Requires a permission in the workspace a request names, enforced by {@link WorkspaceAccess}. On a class, it covers
 * every method that carries none of its own, so a method added later is checked at least as the class.
 * <p>
 * The workspace is the {@code workspace} query parameter, the default workspace when absent, or the path parameter
 * {@link #pathParameter()} names on the endpoints of a workspace itself.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.METHOD})
public @interface PermissionInWorkspace
{
    Permission value();

    /** A path parameter holding the workspace, rather than the {@code workspace} query parameter. */
    String pathParameter() default "";
}
