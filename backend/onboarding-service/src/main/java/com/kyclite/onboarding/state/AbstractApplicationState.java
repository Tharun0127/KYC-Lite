package com.kyclite.onboarding.state;

import com.kyclite.common.error.ErrorCode;
import com.kyclite.common.error.KycException;
import com.kyclite.onboarding.domain.ApplicationStatus;
import com.kyclite.onboarding.domain.ClientApplication;
import java.util.Map;

/**
 * Denies every transition. Each concrete state overrides only what it permits, so a
 * transition nobody explicitly allowed is rejected rather than accidentally available.
 */
public abstract class AbstractApplicationState implements ApplicationState {

    @Override
    public void submit(ClientApplication application, TransitionContext context) {
        throw illegal("submit");
    }

    @Override
    public void beginScreening(ClientApplication application) {
        throw illegal("beginScreening");
    }

    @Override
    public void completeScreening(ClientApplication application) {
        throw illegal("completeScreening");
    }

    @Override
    public void approve(ClientApplication application, TransitionContext context) {
        throw illegal("approve");
    }

    @Override
    public void reject(ClientApplication application, TransitionContext context) {
        throw illegal("reject");
    }

    @Override
    public void assertEditable(ClientApplication application, String actorId) {
        throw new KycException(ErrorCode.APPLICATION_NOT_EDITABLE,
                "Only a DRAFT application may be edited; this one is " + status(),
                Map.of("currentStatus", status().name()));
    }

    /**
     * Moves the application on. Nothing outside this package sets the status field, so
     * every status change in the system passes through here.
     */
    protected void transitionTo(ClientApplication application, ApplicationStatus target) {
        application.setStatus(target);
    }

    protected KycException illegal(String operation) {
        return new KycException(ErrorCode.INVALID_STATE_TRANSITION,
                "Cannot %s an application in status %s".formatted(operation, status()),
                Map.of("operation", operation, "currentStatus", status().name()));
    }

    /**
     * The four-eyes rule: the person who prepared the case may never be the person who
     * signs it off. This is the single control the whole maker-checker model rests on.
     */
    protected void assertSegregationOfDuties(ClientApplication application, TransitionContext context) {
        if (application.getMakerId().equals(context.actorId())) {
            throw new KycException(ErrorCode.SEGREGATION_OF_DUTIES_VIOLATION,
                    "User %s prepared this application and may not also decide it".formatted(context.actorId()),
                    Map.of("makerId", application.getMakerId(), "checkerId", context.actorId()));
        }
    }
}
