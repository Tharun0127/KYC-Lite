package com.kyclite.onboarding.domain;

/**
 * Lifecycle of a client onboarding case.
 *
 * <p>SUBMITTED and SCREENING are transient: a submit drives the case straight through
 * both and leaves it at PENDING_APPROVAL. They exist as distinct states because a
 * screening outage has to park the case somewhere visible, and "stuck in SCREENING" is
 * an operationally meaningful thing for a queue to show.
 */
public enum ApplicationStatus {
    DRAFT,
    SUBMITTED,
    SCREENING,
    PENDING_APPROVAL,
    APPROVED,
    REJECTED;

    /** Terminal states are never left; nothing may be edited or transitioned out of them. */
    public boolean isTerminal() {
        return this == APPROVED || this == REJECTED;
    }
}
