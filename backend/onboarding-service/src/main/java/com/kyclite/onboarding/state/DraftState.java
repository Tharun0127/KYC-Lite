package com.kyclite.onboarding.state;

import com.kyclite.common.error.ErrorCode;
import com.kyclite.common.error.KycException;
import com.kyclite.onboarding.domain.ApplicationStatus;
import com.kyclite.onboarding.domain.ClientApplication;
import java.util.Map;
import org.springframework.stereotype.Component;

/** The maker's working copy: editable, submittable, and withdrawable by its owner. */
@Component
public class DraftState extends AbstractApplicationState {

    @Override
    public ApplicationStatus status() {
        return ApplicationStatus.DRAFT;
    }

    @Override
    public void submit(ClientApplication application, TransitionContext context) {
        // Submitting is an edit of the last resort: it freezes the case. Only the owner may.
        assertEditable(application, context.actorId());
        transitionTo(application, ApplicationStatus.SUBMITTED);
    }

    /**
     * Withdrawal. No four-eyes check here: rejecting your own draft discards work rather
     * than granting anything, and requiring a second person to bin an unfinished form
     * would be control theatre.
     */
    @Override
    public void reject(ClientApplication application, TransitionContext context) {
        assertEditable(application, context.actorId());
        transitionTo(application, ApplicationStatus.REJECTED);
    }

    @Override
    public void assertEditable(ClientApplication application, String actorId) {
        if (!application.getMakerId().equals(actorId)) {
            throw new KycException(ErrorCode.NOT_OWNING_MAKER,
                    "Application %s belongs to %s".formatted(application.getId(), application.getMakerId()),
                    Map.of("makerId", application.getMakerId()));
        }
    }
}
