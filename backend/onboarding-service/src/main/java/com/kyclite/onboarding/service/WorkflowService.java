package com.kyclite.onboarding.service;

import com.kyclite.common.dto.ScreeningRequest;
import com.kyclite.common.dto.ScreeningResponse;
import com.kyclite.common.dto.ScreeningSubjectDto;
import com.kyclite.common.enums.HitDisposition;
import com.kyclite.common.enums.SubjectType;
import com.kyclite.onboarding.audit.AuditIgnore;
import com.kyclite.onboarding.audit.Audited;
import com.kyclite.onboarding.client.ScreeningClient;
import com.kyclite.onboarding.domain.ApplicationStatus;
import com.kyclite.onboarding.domain.AuditEventType;
import com.kyclite.onboarding.domain.ClientApplication;
import com.kyclite.onboarding.domain.ScreeningHit;
import com.kyclite.onboarding.dto.ApplicationRequests;
import com.kyclite.onboarding.repository.ClientApplicationRepository;
import com.kyclite.onboarding.security.AuthenticatedUser;
import com.kyclite.onboarding.security.CurrentUserService;
import com.kyclite.onboarding.state.ApplicationState;
import com.kyclite.onboarding.state.ApplicationStateFactory;
import com.kyclite.onboarding.state.TransitionContext;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The maker-checker workflow.
 *
 * <p>No method here decides whether a transition is legal; each asks the application's
 * current {@link ApplicationState}. This class is responsible for gathering the context
 * that decision needs -- who is acting, how many hits are outstanding -- and for the
 * side effects a permitted transition implies.
 */
@Service
@Slf4j
public class WorkflowService {

    private final ClientApplicationRepository applications;
    private final ApplicationService applicationService;
    private final ApplicationStateFactory states;
    private final ScreeningClient screeningClient;
    private final ScreeningQueryService screeningQueries;
    private final CurrentUserService currentUser;

    public WorkflowService(ClientApplicationRepository applications,
                           ApplicationService applicationService,
                           ApplicationStateFactory states,
                           ScreeningClient screeningClient,
                           ScreeningQueryService screeningQueries,
                           CurrentUserService currentUser) {
        this.applications = applications;
        this.applicationService = applicationService;
        this.states = states;
        this.screeningClient = screeningClient;
        this.screeningQueries = screeningQueries;
        this.currentUser = currentUser;
    }

    /**
     * DRAFT to PENDING_APPROVAL, by way of screening.
     *
     * <p>The case passes through SUBMITTED and SCREENING in one call in the happy path.
     * When screening is unavailable it stops at SCREENING and stays there until
     * {@link #retryScreening} succeeds -- never advancing to a state a checker could
     * approve from.
     */
    @Audited(AuditEventType.APPLICATION_SUBMITTED)
    @Transactional
    public ClientApplication submit(UUID applicationId) {
        ClientApplication application = applicationService.require(applicationId);
        AuthenticatedUser actor = currentUser.require();

        // DraftState.submit enforces both that the case is a draft and that this actor owns it.
        states.stateOf(application).submit(application, TransitionContext.of(actor.username(), actor.role()));

        // Rescore against the data as submitted, so the checker sees the score that
        // belongs to this version of the case.
        applicationService.assessAndStore(application);

        states.stateOf(application).beginScreening(application);
        runScreening(application);

        return applications.saveAndFlush(application);
    }

    /**
     * Re-attempts screening for a case parked in SCREENING.
     *
     * <p>Exposed as its own endpoint because a case stuck behind an open circuit breaker
     * needs an operator action that does not require the maker to resubmit and does not
     * reset the audit trail.
     */
    @Audited(AuditEventType.SCREENING_COMPLETED)
    @Transactional
    public ClientApplication retryScreening(UUID applicationId) {
        ClientApplication application = applicationService.require(applicationId);
        if (application.getStatus() != ApplicationStatus.SCREENING) {
            throw new com.kyclite.common.error.KycException(
                    com.kyclite.common.error.ErrorCode.INVALID_STATE_TRANSITION,
                    "Only an application parked in SCREENING can be retried; this one is "
                            + application.getStatus(),
                    java.util.Map.of("currentStatus", application.getStatus().name()));
        }
        runScreening(application);
        return applications.saveAndFlush(application);
    }

    @Audited(AuditEventType.APPLICATION_APPROVED)
    @Transactional
    public ClientApplication approve(UUID applicationId, @AuditIgnore ApplicationRequests.Decision decision) {
        return decide(applicationId, decision, true);
    }

    @Audited(AuditEventType.APPLICATION_REJECTED)
    @Transactional
    public ClientApplication reject(UUID applicationId, @AuditIgnore ApplicationRequests.Decision decision) {
        return decide(applicationId, decision, false);
    }

    /**
     * Records an analyst verdict on one hit and re-derives the rating.
     *
     * <p>A verdict of TRUE_MATCH forces the case to HIGH immediately rather than at
     * approval time, so the queue shows the true position without anyone having to open
     * the case.
     */
    @Audited(AuditEventType.HIT_DISPOSITIONED)
    @Transactional
    public ClientApplication dispositionHit(UUID applicationId,
                                            UUID hitId,
                                            ApplicationRequests.DispositionHit request) {
        ClientApplication application = applicationService.require(applicationId);
        AuthenticatedUser actor = currentUser.require();

        if (request.disposition() == HitDisposition.PENDING) {
            throw new com.kyclite.common.error.KycException(
                    com.kyclite.common.error.ErrorCode.VALIDATION_FAILED,
                    "A disposition must be TRUE_MATCH or FALSE_POSITIVE; PENDING is the absence of one");
        }

        ScreeningHit hit = screeningQueries.requireHit(applicationId, hitId);
        hit.disposition(request.disposition(), actor.username(), request.comment());

        applicationService.assessAndStore(application);
        return applications.saveAndFlush(application);
    }

    private ClientApplication decide(UUID applicationId,
                                     ApplicationRequests.Decision decision,
                                     boolean approve) {
        ClientApplication application = applicationService.require(applicationId);
        AuthenticatedUser actor = currentUser.require();

        TransitionContext context = new TransitionContext(
                actor.username(),
                actor.role(),
                screeningQueries.countPendingHits(applicationId),
                screeningQueries.countTrueMatchHits(applicationId),
                decision == null ? null : decision.comment());

        ApplicationState state = states.stateOf(application);
        if (approve) {
            state.approve(application, context);
        } else {
            state.reject(application, context);
        }
        return applications.saveAndFlush(application);
    }

    /**
     * Screens the entity and every beneficial owner, then advances the case if a result
     * came back. An unavailable screening service leaves the application in SCREENING.
     */
    private void runScreening(ClientApplication application) {
        ScreeningRequest request = new ScreeningRequest(application.getId(), subjectsOf(application));
        Optional<ScreeningResponse> response = screeningClient.screen(request);

        if (response.isEmpty()) {
            log.warn("Application {} parked in SCREENING: no result from the screening service",
                    application.getId());
            return;
        }

        screeningQueries.record(application.getId(), response.get());
        applicationService.assessAndStore(application);
        states.stateOf(application).completeScreening(application);
    }

    private List<ScreeningSubjectDto> subjectsOf(ClientApplication application) {
        List<ScreeningSubjectDto> subjects = new ArrayList<>(application.getBeneficialOwners().size() + 1);
        subjects.add(new ScreeningSubjectDto(application.getLegalName(), SubjectType.ENTITY));
        application.getBeneficialOwners().forEach(owner ->
                subjects.add(new ScreeningSubjectDto(owner.getFullName(), SubjectType.INDIVIDUAL)));
        return subjects;
    }
}
