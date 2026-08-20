package com.kyclite.onboarding.state;

import com.kyclite.onboarding.domain.ApplicationStatus;
import com.kyclite.onboarding.domain.ClientApplication;
import org.springframework.stereotype.Component;

/**
 * Accepted for processing, not yet screened.
 *
 * <p>Transient in the happy path, but it is a real state: if the platform stops between
 * accepting a submission and reaching the screening service, the case is visibly stuck
 * here rather than indistinguishable from a draft.
 */
@Component
public class SubmittedState extends AbstractApplicationState {

    @Override
    public ApplicationStatus status() {
        return ApplicationStatus.SUBMITTED;
    }

    @Override
    public void beginScreening(ClientApplication application) {
        transitionTo(application, ApplicationStatus.SCREENING);
    }
}
