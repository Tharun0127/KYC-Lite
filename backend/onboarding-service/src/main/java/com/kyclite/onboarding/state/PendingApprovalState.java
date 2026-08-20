package com.kyclite.onboarding.state;

import com.kyclite.common.error.ErrorCode;
import com.kyclite.common.error.KycException;
import com.kyclite.onboarding.domain.ApplicationStatus;
import com.kyclite.onboarding.domain.ClientApplication;
import com.kyclite.onboarding.domain.RiskRating;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Screened, scored, and waiting on an independent checker. */
@Component
public class PendingApprovalState extends AbstractApplicationState {

    @Override
    public ApplicationStatus status() {
        return ApplicationStatus.PENDING_APPROVAL;
    }

    /**
     * Approval gates, in order of severity.
     *
     * <ol>
     *   <li>Four-eyes: the maker may not sign off their own case (403).</li>
     *   <li>A confirmed sanctions match blocks the case permanently (409).</li>
     *   <li>Undispositioned hits mean the review is unfinished (422).</li>
     * </ol>
     *
     * <p>The sanctions check is evaluated before the completeness check so that a case
     * with a confirmed match reports the permanent block rather than sending the checker
     * off to finish dispositioning hits that cannot change the outcome.
     */
    @Override
    public void approve(ClientApplication application, TransitionContext context) {
        assertSegregationOfDuties(application, context);

        if (context.trueMatchHits() > 0) {
            throw new KycException(ErrorCode.SANCTIONS_MATCH_BLOCK,
                    "Application %s carries %d confirmed sanctions match(es) and cannot be approved"
                            .formatted(application.getId(), context.trueMatchHits()),
                    Map.of("trueMatchHits", context.trueMatchHits()));
        }

        if (context.pendingHits() > 0) {
            throw new KycException(ErrorCode.UNDISPOSITIONED_HITS,
                    "%d screening hit(s) still await a disposition".formatted(context.pendingHits()),
                    Map.of("pendingHits", context.pendingHits()));
        }

        application.setCheckerId(context.actorId());
        transitionTo(application, ApplicationStatus.APPROVED);
    }

    /**
     * Rejection is always available to an independent checker: there is no state of the
     * evidence in which declining a client needs to be blocked.
     */
    @Override
    public void reject(ClientApplication application, TransitionContext context) {
        assertSegregationOfDuties(application, context);
        application.setCheckerId(context.actorId());
        transitionTo(application, ApplicationStatus.REJECTED);
    }

    /** A confirmed match forces the rating to HIGH regardless of the computed score. */
    public static boolean forcesHighRisk(int trueMatchHits) {
        return trueMatchHits > 0;
    }

    /** Convenience for callers applying the sanctions override to a computed rating. */
    public static RiskRating overrideRating(RiskRating computed, int trueMatchHits) {
        return forcesHighRisk(trueMatchHits) ? RiskRating.HIGH : computed;
    }
}
