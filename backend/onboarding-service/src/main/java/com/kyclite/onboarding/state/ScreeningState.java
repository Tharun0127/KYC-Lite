package com.kyclite.onboarding.state;

import com.kyclite.onboarding.domain.ApplicationStatus;
import com.kyclite.onboarding.domain.ClientApplication;
import org.springframework.stereotype.Component;

/**
 * Awaiting a sanctions screening result.
 *
 * <p>This is where a case parks when the screening service is unavailable and the
 * circuit breaker opens. It stays here, retryable, rather than advancing unscreened --
 * an unscreened approval is the failure this system exists to prevent.
 */
@Component
public class ScreeningState extends AbstractApplicationState {

    @Override
    public ApplicationStatus status() {
        return ApplicationStatus.SCREENING;
    }

    @Override
    public void completeScreening(ClientApplication application) {
        transitionTo(application, ApplicationStatus.PENDING_APPROVAL);
    }
}
