package com.kyclite.onboarding.state;

import com.kyclite.onboarding.domain.ApplicationStatus;
import com.kyclite.onboarding.domain.ClientApplication;

/**
 * One class per lifecycle status, each owning the transitions that are legal from it.
 *
 * <p>The alternative -- a switch over the status enum inside the workflow service --
 * puts every rule for every status in one method and makes "what can happen from
 * PENDING_APPROVAL?" a question you answer by reading the whole thing. Here it is the
 * class named PendingApprovalState, and anything it does not override is illegal by
 * default, so adding a status cannot silently inherit permissions.
 */
public interface ApplicationState {

    /** The status this state represents. */
    ApplicationStatus status();

    /** DRAFT to SUBMITTED. */
    void submit(ClientApplication application, TransitionContext context);

    /** SUBMITTED to SCREENING, driven by the platform rather than by a user. */
    void beginScreening(ClientApplication application);

    /** SCREENING to PENDING_APPROVAL, once a screening result has been recorded. */
    void completeScreening(ClientApplication application);

    /** PENDING_APPROVAL to APPROVED, subject to the four-eyes and sanctions rules. */
    void approve(ClientApplication application, TransitionContext context);

    /** DRAFT or PENDING_APPROVAL to REJECTED. */
    void reject(ClientApplication application, TransitionContext context);

    /**
     * Fails unless the application may be edited by this actor.
     *
     * @throws com.kyclite.common.error.KycException with APPLICATION_NOT_EDITABLE or
     *         NOT_OWNING_MAKER
     */
    void assertEditable(ClientApplication application, String actorId);
}
