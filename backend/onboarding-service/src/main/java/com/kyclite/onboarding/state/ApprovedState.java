package com.kyclite.onboarding.state;

import com.kyclite.onboarding.domain.ApplicationStatus;
import org.springframework.stereotype.Component;

/** Terminal. The client is onboarded; any later change is a new case, not an edit. */
@Component
public class ApprovedState extends AbstractApplicationState {

    @Override
    public ApplicationStatus status() {
        return ApplicationStatus.APPROVED;
    }
}
