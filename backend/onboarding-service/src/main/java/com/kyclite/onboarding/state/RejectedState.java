package com.kyclite.onboarding.state;

import com.kyclite.onboarding.domain.ApplicationStatus;
import org.springframework.stereotype.Component;

/** Terminal. Declined or withdrawn; retained for the audit trail, never reopened. */
@Component
public class RejectedState extends AbstractApplicationState {

    @Override
    public ApplicationStatus status() {
        return ApplicationStatus.REJECTED;
    }
}
