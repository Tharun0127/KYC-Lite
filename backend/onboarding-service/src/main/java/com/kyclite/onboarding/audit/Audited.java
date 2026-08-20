package com.kyclite.onboarding.audit;

import com.kyclite.onboarding.domain.AuditEventType;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a service method whose effect must reach the regulatory journal.
 *
 * <p>The alternative is an {@code auditRepository.save(...)} line at the end of every
 * workflow method, which is fine until the day someone adds a seventh method and forgets
 * one -- and a missing audit row is not something a functional test notices.
 *
 * <p>The annotated method must either take the application id as a parameter or return
 * the {@link com.kyclite.onboarding.domain.ClientApplication} it acted on, so the aspect
 * can identify the case. Both is best: the id gives the aspect the "before" status.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface Audited {

    AuditEventType value();
}
