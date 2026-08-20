package com.kyclite.onboarding.audit;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Keeps a parameter out of the journalled payload.
 *
 * <p>The journal is read by people investigating a decision years later; it should carry
 * what the actor supplied, not whatever plumbing the method happened to need.
 */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface AuditIgnore {
}
