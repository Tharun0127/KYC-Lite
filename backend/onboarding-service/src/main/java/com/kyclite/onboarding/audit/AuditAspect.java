package com.kyclite.onboarding.audit;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kyclite.onboarding.domain.ApplicationStatus;
import com.kyclite.onboarding.domain.AuditEvent;
import com.kyclite.onboarding.domain.ClientApplication;
import com.kyclite.onboarding.repository.AuditEventRepository;
import com.kyclite.onboarding.repository.ClientApplicationRepository;
import com.kyclite.onboarding.security.AuthenticatedUser;
import com.kyclite.onboarding.security.CurrentUserService;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Writes one {@link AuditEvent} for every {@link Audited} service call.
 *
 * <p>Ordering matters more than it looks. {@code @EnableTransactionManagement} is
 * configured at highest precedence in {@link com.kyclite.onboarding.config.AopConfig},
 * and this aspect at lowest, so the transaction proxy sits <em>outside</em> this advice.
 * The audit row therefore joins the caller's transaction and commits or rolls back with
 * the change it describes. If the aspect ran outside the transaction instead, a rolled
 * back approval would leave an audit row claiming it happened.
 *
 * <p>The event is written only on success. A rejected transition is a failed request,
 * not a state change, and the journal records what the case did, not what was attempted.
 */
@Aspect
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
@Slf4j
public class AuditAspect {

    private final AuditEventRepository auditEvents;
    private final ClientApplicationRepository applications;
    private final CurrentUserService currentUser;
    private final ObjectMapper objectMapper;

    public AuditAspect(AuditEventRepository auditEvents,
                       ClientApplicationRepository applications,
                       CurrentUserService currentUser,
                       ObjectMapper objectMapper) {
        this.auditEvents = auditEvents;
        this.applications = applications;
        this.currentUser = currentUser;
        this.objectMapper = objectMapper;
    }

    @Around("@annotation(audited)")
    public Object journal(ProceedingJoinPoint joinPoint, Audited audited) throws Throwable {
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        Method method = signature.getMethod();

        UUID applicationId = applicationIdArgument(method, joinPoint.getArgs());
        ApplicationStatus fromStatus = applicationId == null
                ? null
                : applications.findStatusById(applicationId).orElse(null);

        Object result = joinPoint.proceed();

        UUID resolvedId = applicationId != null ? applicationId : applicationIdOfResult(result);
        if (resolvedId == null) {
            // Nothing to attach the event to; failing the business operation over a
            // journalling defect would be the wrong trade, so this is loud but not fatal.
            log.error("@Audited {} on {} produced no application id; no audit event written",
                    audited.value(), method.getName());
            return result;
        }

        AuthenticatedUser actor = currentUser.require();
        auditEvents.save(AuditEvent.builder()
                .id(UUID.randomUUID())
                .applicationId(resolvedId)
                .eventType(audited.value())
                .fromStatus(fromStatus)
                .toStatus(statusOfResult(result))
                .actorId(actor.username())
                .actorRole(actor.role())
                .payloadJson(payloadOf(method, joinPoint.getArgs()))
                .occurredAt(Instant.now())
                .build());

        return result;
    }

    private UUID applicationIdArgument(Method method, Object[] args) {
        Parameter[] parameters = method.getParameters();
        for (int i = 0; i < parameters.length; i++) {
            if (args[i] instanceof UUID id && parameters[i].getName().toLowerCase(java.util.Locale.ROOT)
                    .contains("applicationid")) {
                return id;
            }
        }
        // Fall back to the first UUID argument for methods that name it simply "id".
        for (Object arg : args) {
            if (arg instanceof UUID id) {
                return id;
            }
        }
        return null;
    }

    private UUID applicationIdOfResult(Object result) {
        return result instanceof ClientApplication application ? application.getId() : null;
    }

    private ApplicationStatus statusOfResult(Object result) {
        return result instanceof ClientApplication application ? application.getStatus() : null;
    }

    /**
     * Serialises what the actor supplied, keyed by parameter name. Requires
     * {@code -parameters}, which the build sets; without it the keys would be arg0, arg1.
     */
    private String payloadOf(Method method, Object[] args) {
        Parameter[] parameters = method.getParameters();
        Map<String, Object> payload = new LinkedHashMap<>();
        for (int i = 0; i < parameters.length; i++) {
            if (parameters[i].isAnnotationPresent(AuditIgnore.class) || args[i] instanceof UUID) {
                continue;
            }
            payload.put(parameters[i].getName(), args[i]);
        }
        if (payload.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            log.warn("Could not serialise the audit payload for {}: {}", method.getName(), e.getMessage());
            return "{\"serialisationError\":\"%s\"}".formatted(e.getOriginalMessage());
        }
    }
}
