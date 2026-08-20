package com.kyclite.onboarding.state;

import com.kyclite.common.enums.Role;

/**
 * Everything a state needs to decide whether a transition is allowed, gathered by the
 * service layer so the state objects stay free of repositories.
 *
 * @param actorId the authenticated user requesting the transition
 * @param actorRole the role that user is acting in
 * @param pendingHits screening hits still awaiting an analyst verdict
 * @param trueMatchHits hits already confirmed as genuine sanctions matches
 * @param comment free-text rationale, journalled with the resulting audit event
 */
public record TransitionContext(
        String actorId,
        Role actorRole,
        int pendingHits,
        int trueMatchHits,
        String comment) {

    /** For transitions that carry no screening context, such as submitting a draft. */
    public static TransitionContext of(String actorId, Role actorRole) {
        return new TransitionContext(actorId, actorRole, 0, 0, null);
    }
}
