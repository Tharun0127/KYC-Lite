package com.kyclite.onboarding.service;

import com.kyclite.onboarding.domain.ClientApplication;
import com.kyclite.onboarding.domain.RiskRating;
import com.kyclite.onboarding.dto.ApplicationResponses;
import com.kyclite.onboarding.mapper.ApplicationMapper;
import com.kyclite.onboarding.risk.JavaRiskScoringService;
import com.kyclite.onboarding.risk.RiskAssessment;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Builds the API read models from the aggregate and its satellites.
 *
 * <p>The factor breakdown always comes from the Java engine, because it is the only one
 * that can explain a score; when Oracle is the system of record the stored total is
 * shown alongside it. That keeps the displayed total and the stored total the same
 * number even if the two engines ever disagreed.
 */
@Component
public class ApplicationAssembler {

    private final ApplicationMapper mapper;
    private final JavaRiskScoringService javaEngine;
    private final ScreeningQueryService screeningQueries;
    private final ApplicationService applications;

    public ApplicationAssembler(ApplicationMapper mapper,
                                JavaRiskScoringService javaEngine,
                                ScreeningQueryService screeningQueries,
                                ApplicationService applications) {
        this.mapper = mapper;
        this.javaEngine = javaEngine;
        this.screeningQueries = screeningQueries;
        this.applications = applications;
    }

    @Transactional(readOnly = true)
    public ApplicationResponses.ApplicationSummary toSummary(ClientApplication application) {
        return mapper.toSummary(application, screeningQueries.countPendingHits(application.getId()));
    }

    /**
     * Reloads the case inside this transaction before rendering it.
     *
     * <p>Callers hand over an id rather than an entity because the write that produced it
     * has already committed: its transaction is closed and the aggregate is detached, so
     * touching a lazy collection here would fail. Reloading costs one query and removes a
     * whole class of LazyInitializationException from every write endpoint.
     */
    @Transactional(readOnly = true)
    public ApplicationResponses.ApplicationDetail toDetail(UUID applicationId) {
        ClientApplication application = applications.require(applicationId);
        RiskAssessment explained = javaEngine.explain(application);
        boolean sanctionsOverride = screeningQueries.countTrueMatchHits(application.getId()) > 0;

        // The stored score is authoritative; the live breakdown explains how it was reached.
        Integer score = application.getRiskScore() != null ? application.getRiskScore() : explained.score();
        RiskRating rating = application.getRiskRating() != null
                ? application.getRiskRating()
                : (sanctionsOverride ? RiskRating.HIGH : explained.rating());

        ApplicationResponses.RiskAssessmentView risk = new ApplicationResponses.RiskAssessmentView(
                score, rating, sanctionsOverride, mapper.toFactorViews(explained.factors()));

        List<ApplicationResponses.ScreeningResultView> screening =
                mapper.toResultViews(screeningQueries.findForApplication(application.getId()));

        return new ApplicationResponses.ApplicationDetail(
                application.getId(),
                application.getLegalName(),
                application.getEntityType(),
                application.getCountryOfIncorporation(),
                application.getCountryOfOperation(),
                application.getIndustryCode(),
                application.getAnnualTurnoverUsd(),
                application.getExpectedMonthlyVolumeUsd(),
                application.isPep(),
                application.getOwnershipLayers(),
                application.getStatus(),
                score,
                rating,
                application.getMakerId(),
                application.getCheckerId(),
                application.getCreatedAt(),
                application.getUpdatedAt(),
                application.getVersion(),
                mapper.toUbos(application.getBeneficialOwners()),
                mapper.toTaxResidencies(application.getTaxResidencies()),
                risk,
                screening);
    }
}
