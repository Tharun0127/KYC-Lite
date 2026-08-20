package com.kyclite.onboarding.exception;

import com.kyclite.common.error.ErrorCode;
import com.kyclite.common.error.RestExceptionHandler;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Onboarding-specific failures, layered over the shared RFC 7807 advice.
 *
 * <p>Registered at highest precedence so these handlers win; anything they do not claim
 * falls through to {@link RestExceptionHandler}.
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class OnboardingExceptionHandler extends RestExceptionHandler {

    /**
     * A losing concurrent write. Distinct from the explicit version check in the service:
     * that one catches a client editing a stale copy, this one catches two writes racing
     * inside the same instant.
     */
    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ProblemDetail handleOptimisticLock(OptimisticLockingFailureException ex,
                                              HttpServletRequest request) {
        return base(ErrorCode.OPTIMISTIC_LOCK_CONFLICT,
                ErrorCode.OPTIMISTIC_LOCK_CONFLICT.status(),
                "The case was modified by another user while you were working on it; reload and retry",
                request);
    }

    /**
     * A role that may not perform this operation. Spring Security raises this from the
     * {@code @PreAuthorize} checks on the controller methods.
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
        return base(ErrorCode.FORBIDDEN_ROLE,
                ErrorCode.FORBIDDEN_ROLE.status(),
                "The authenticated role may not perform this action",
                request);
    }
}
