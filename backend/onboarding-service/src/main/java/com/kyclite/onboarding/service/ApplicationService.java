package com.kyclite.onboarding.service;

import com.kyclite.common.error.ErrorCode;
import com.kyclite.common.error.KycException;
import com.kyclite.common.error.NotFoundException;
import com.kyclite.onboarding.audit.Audited;
import com.kyclite.onboarding.domain.ApplicationStatus;
import com.kyclite.onboarding.domain.AuditEventType;
import com.kyclite.onboarding.domain.ClientApplication;
import com.kyclite.onboarding.domain.RiskRating;
import com.kyclite.onboarding.domain.TaxResidency;
import com.kyclite.onboarding.domain.UltimateBeneficialOwner;
import com.kyclite.onboarding.dto.ApplicationRequests;
import com.kyclite.onboarding.repository.ClientApplicationRepository;
import com.kyclite.onboarding.repository.ClientApplicationSpecifications;
import com.kyclite.onboarding.repository.CountryRiskRepository;
import com.kyclite.onboarding.repository.IndustryRiskRepository;
import com.kyclite.onboarding.risk.RiskAssessment;
import com.kyclite.onboarding.risk.RiskAssessmentService;
import com.kyclite.onboarding.security.CurrentUserService;
import com.kyclite.onboarding.state.ApplicationStateFactory;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Case file lifecycle outside the workflow transitions: creation, editing and retrieval.
 *
 * <p>The Customer Risk Assessment is recomputed on every write rather than only at
 * submission, so the score a maker sees while editing is the score the checker will see,
 * and a checker never has to wonder whether a rating predates the last change.
 */
@Service
@Slf4j
public class ApplicationService {

    private static final BigDecimal MAX_TOTAL_OWNERSHIP = new BigDecimal("100");

    private final ClientApplicationRepository applications;
    private final CountryRiskRepository countries;
    private final IndustryRiskRepository industries;
    private final RiskAssessmentService riskAssessmentService;
    private final ApplicationStateFactory states;
    private final CurrentUserService currentUser;
    private final ScreeningQueryService screeningQueries;

    public ApplicationService(ClientApplicationRepository applications,
                              CountryRiskRepository countries,
                              IndustryRiskRepository industries,
                              RiskAssessmentService riskAssessmentService,
                              ApplicationStateFactory states,
                              CurrentUserService currentUser,
                              ScreeningQueryService screeningQueries) {
        this.applications = applications;
        this.countries = countries;
        this.industries = industries;
        this.riskAssessmentService = riskAssessmentService;
        this.states = states;
        this.currentUser = currentUser;
        this.screeningQueries = screeningQueries;
    }

    @Audited(AuditEventType.APPLICATION_CREATED)
    @Transactional
    public ClientApplication create(ApplicationRequests.CreateApplication request) {
        String makerId = currentUser.require().username();

        ClientApplication application = ClientApplication.builder()
                .id(UUID.randomUUID())
                .legalName(request.legalName().trim())
                .entityType(request.entityType())
                .countryOfIncorporation(request.countryOfIncorporation())
                .countryOfOperation(request.countryOfOperation())
                .industryCode(request.industryCode())
                .annualTurnoverUsd(request.annualTurnoverUsd())
                .expectedMonthlyVolumeUsd(request.expectedMonthlyVolumeUsd())
                .pep(request.pep())
                .ownershipLayers(request.ownershipLayers())
                .status(ApplicationStatus.DRAFT)
                .makerId(makerId)
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();

        applyPayload(application, request.beneficialOwners(), request.taxResidencies(),
                request.countryOfIncorporation(), request.countryOfOperation(), request.industryCode());

        ClientApplication saved = applications.saveAndFlush(application);
        assessAndStore(saved);
        return saved;
    }

    @Audited(AuditEventType.APPLICATION_UPDATED)
    @Transactional
    public ClientApplication update(UUID applicationId, ApplicationRequests.UpdateApplication request) {
        ClientApplication application = require(applicationId);
        String actorId = currentUser.require().username();

        // Editability first: telling a checker their edit lost a race would imply they
        // were allowed to make it.
        states.stateOf(application).assertEditable(application, actorId);
        assertVersionMatches(application, request.version());

        application.setLegalName(request.legalName().trim());
        application.setEntityType(request.entityType());
        application.setCountryOfIncorporation(request.countryOfIncorporation());
        application.setCountryOfOperation(request.countryOfOperation());
        application.setIndustryCode(request.industryCode());
        application.setAnnualTurnoverUsd(request.annualTurnoverUsd());
        application.setExpectedMonthlyVolumeUsd(request.expectedMonthlyVolumeUsd());
        application.setPep(request.pep());
        application.setOwnershipLayers(request.ownershipLayers());

        applyPayload(application, request.beneficialOwners(), request.taxResidencies(),
                request.countryOfIncorporation(), request.countryOfOperation(), request.industryCode());

        ClientApplication saved = applications.saveAndFlush(application);
        assessAndStore(saved);
        return saved;
    }

    @Transactional(readOnly = true)
    public ClientApplication require(UUID applicationId) {
        return applications.findById(applicationId)
                .orElseThrow(() -> new NotFoundException(ErrorCode.APPLICATION_NOT_FOUND, applicationId));
    }

    @Transactional(readOnly = true)
    public Page<ClientApplication> search(ApplicationStatus status,
                                          RiskRating riskRating,
                                          String legalNameFragment,
                                          Pageable pageable) {
        Specification<ClientApplication> specification = Specification
                .allOf(ClientApplicationSpecifications.hasStatus(status),
                        ClientApplicationSpecifications.hasRiskRating(riskRating),
                        ClientApplicationSpecifications.legalNameContains(legalNameFragment));
        return applications.findAll(specification, pageable);
    }

    /**
     * Recomputes and stores the CRA.
     *
     * <p>A confirmed sanctions match forces HIGH regardless of the arithmetic; the
     * numeric score is left untouched so the override is visible as an override rather
     * than disguised as a high score.
     */
    @Transactional
    public RiskAssessment assessAndStore(ClientApplication application) {
        RiskAssessment assessment = riskAssessmentService.assess(application);
        boolean sanctionsOverride = screeningQueries.countTrueMatchHits(application.getId()) > 0;

        application.setRiskScore(assessment.score());
        application.setRiskRating(sanctionsOverride ? RiskRating.HIGH : assessment.rating());
        return assessment;
    }

    private void applyPayload(ClientApplication application,
                              List<ApplicationRequests.UboPayload> owners,
                              List<ApplicationRequests.TaxResidencyPayload> residencies,
                              String incorporation,
                              String operation,
                              String industryCode) {
        assertReferenceDataExists(incorporation, operation, industryCode);

        List<ApplicationRequests.UboPayload> safeOwners = owners == null ? List.of() : owners;
        assertOwnershipWithinLimit(safeOwners);

        List<UltimateBeneficialOwner> mappedOwners = new ArrayList<>(safeOwners.size());
        for (ApplicationRequests.UboPayload payload : safeOwners) {
            mappedOwners.add(UltimateBeneficialOwner.builder()
                    .id(UUID.randomUUID())
                    .fullName(payload.fullName().trim())
                    .dateOfBirth(payload.dateOfBirth())
                    .nationality(payload.nationality())
                    .ownershipPercentage(payload.ownershipPercentage())
                    .pep(payload.pep())
                    .build());
        }
        application.replaceBeneficialOwners(mappedOwners);

        List<ApplicationRequests.TaxResidencyPayload> safeResidencies =
                residencies == null ? List.of() : residencies;
        List<TaxResidency> mappedResidencies = new ArrayList<>(safeResidencies.size());
        for (ApplicationRequests.TaxResidencyPayload payload : safeResidencies) {
            mappedResidencies.add(TaxResidency.builder()
                    .id(UUID.randomUUID())
                    .country(payload.country())
                    .tin(payload.tin().trim())
                    .crsReportable(payload.crsReportable())
                    .fatcaReportable(payload.fatcaReportable())
                    .build());
        }
        application.replaceTaxResidencies(mappedResidencies);
    }

    /**
     * Beneficial ownership over 100% is arithmetically impossible and always a data
     * entry error, so it is rejected rather than scored.
     */
    private void assertOwnershipWithinLimit(List<ApplicationRequests.UboPayload> owners) {
        BigDecimal total = owners.stream()
                .map(ApplicationRequests.UboPayload::ownershipPercentage)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        if (total.compareTo(MAX_TOTAL_OWNERSHIP) > 0) {
            throw new KycException(ErrorCode.OWNERSHIP_EXCEEDS_100,
                    "Beneficial ownership totals %s%%, which exceeds 100%%".formatted(total.toPlainString()),
                    Map.of("totalOwnershipPercentage", total));
        }
    }

    /**
     * Checked here rather than left to the foreign keys: a constraint violation surfaces
     * as an opaque 500 naming an Oracle constraint, which tells the maker nothing.
     */
    private void assertReferenceDataExists(String incorporation, String operation, String industryCode) {
        Map<String, Object> unknown = new LinkedHashMap<>();
        if (!countries.existsById(incorporation)) {
            unknown.put("countryOfIncorporation", incorporation);
        }
        if (!countries.existsById(operation)) {
            unknown.put("countryOfOperation", operation);
        }
        if (!industries.existsById(industryCode)) {
            unknown.put("industryCode", industryCode);
        }
        if (!unknown.isEmpty()) {
            throw new KycException(ErrorCode.VALIDATION_FAILED,
                    "Unknown reference data: " + unknown, unknown);
        }
    }

    /**
     * Explicit stale-write check so a lost update is a deterministic 409 rather than
     * whichever of two racing commits happened to arrive second.
     */
    private void assertVersionMatches(ClientApplication application, long expectedVersion) {
        if (application.getVersion() != expectedVersion) {
            throw new KycException(ErrorCode.OPTIMISTIC_LOCK_CONFLICT,
                    "Application %s has moved on to version %d; you are editing version %d"
                            .formatted(application.getId(), application.getVersion(), expectedVersion),
                    Map.of("currentVersion", application.getVersion(), "submittedVersion", expectedVersion));
        }
    }
}
