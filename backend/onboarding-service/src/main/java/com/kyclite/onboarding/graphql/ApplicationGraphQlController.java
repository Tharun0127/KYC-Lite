package com.kyclite.onboarding.graphql;

import com.kyclite.onboarding.domain.ApplicationStatus;
import com.kyclite.onboarding.domain.AuditEvent;
import com.kyclite.onboarding.domain.ClientApplication;
import com.kyclite.onboarding.domain.RiskRating;
import com.kyclite.onboarding.domain.TaxResidency;
import com.kyclite.onboarding.domain.UltimateBeneficialOwner;
import com.kyclite.onboarding.repository.AuditEventRepository;
import com.kyclite.onboarding.repository.BeneficialOwnerRepository;
import com.kyclite.onboarding.repository.TaxResidencyRepository;
import com.kyclite.onboarding.service.ApplicationService;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.BatchMapping;
import org.springframework.graphql.data.method.annotation.QueryMapping;
import org.springframework.graphql.data.method.annotation.SchemaMapping;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;

/**
 * The read-only GraphQL surface.
 *
 * <p>The nested collections are resolved with {@link BatchMapping} rather than
 * {@code @SchemaMapping}. The difference matters: a page of twenty applications, each
 * selecting {@code beneficialOwners}, resolves through a per-item mapping as twenty
 * separate queries, and adding {@code taxResidencies} and {@code auditEvents} makes it
 * sixty. Batch mapping collects the whole page and issues one {@code where
 * application_id in (...)} per collection -- three queries regardless of page size.
 *
 * <p>Timestamps and decimals are rendered explicitly rather than left to scalar
 * coercion, so what the schema promises is what the resolver actually produces.
 */
@Controller
public class ApplicationGraphQlController {

    private static final int MAX_PAGE_SIZE = 100;

    private final ApplicationService applicationService;
    private final BeneficialOwnerRepository beneficialOwners;
    private final TaxResidencyRepository taxResidencies;
    private final AuditEventRepository auditEvents;

    public ApplicationGraphQlController(ApplicationService applicationService,
                                        BeneficialOwnerRepository beneficialOwners,
                                        TaxResidencyRepository taxResidencies,
                                        AuditEventRepository auditEvents) {
        this.applicationService = applicationService;
        this.beneficialOwners = beneficialOwners;
        this.taxResidencies = taxResidencies;
        this.auditEvents = auditEvents;
    }

    @QueryMapping
    @PreAuthorize("hasAnyRole('MAKER','CHECKER')")
    @Transactional(readOnly = true)
    public ClientApplication application(@Argument UUID id) {
        return applicationService.require(id);
    }

    @QueryMapping
    @PreAuthorize("hasAnyRole('MAKER','CHECKER')")
    @Transactional(readOnly = true)
    public ApplicationPage applications(@Argument ApplicationStatus status,
                                        @Argument RiskRating riskRating,
                                        @Argument int page,
                                        @Argument int size) {
        // A GraphQL client can ask for any page size; the server decides what it will serve.
        int effectiveSize = Math.clamp(size, 1, MAX_PAGE_SIZE);
        Page<ClientApplication> result = applicationService.search(status, riskRating, null,
                PageRequest.of(Math.max(page, 0), effectiveSize, Sort.by(Sort.Direction.DESC, "updatedAt")));

        return new ApplicationPage(
                result.getContent(),
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages());
    }

    @BatchMapping(typeName = "Application", field = "beneficialOwners")
    @Transactional(readOnly = true)
    public Map<ClientApplication, List<UltimateBeneficialOwner>> beneficialOwners(
            List<ClientApplication> applications) {
        Map<UUID, List<UltimateBeneficialOwner>> byApplication = beneficialOwners
                .findByApplicationIdIn(idsOf(applications))
                .stream()
                .collect(Collectors.groupingBy(UltimateBeneficialOwner::getApplicationId));

        return index(applications, byApplication);
    }

    @BatchMapping(typeName = "Application", field = "taxResidencies")
    @Transactional(readOnly = true)
    public Map<ClientApplication, List<TaxResidency>> taxResidencies(List<ClientApplication> applications) {
        Map<UUID, List<TaxResidency>> byApplication = taxResidencies
                .findByApplicationIdIn(idsOf(applications))
                .stream()
                .collect(Collectors.groupingBy(TaxResidency::getApplicationId));

        return index(applications, byApplication);
    }

    @BatchMapping(typeName = "Application", field = "auditEvents")
    @Transactional(readOnly = true)
    public Map<ClientApplication, List<AuditEvent>> auditEvents(List<ClientApplication> applications) {
        Map<UUID, List<AuditEvent>> byApplication = auditEvents
                .findByApplicationIdInOrderByOccurredAtAsc(idsOf(applications))
                .stream()
                .collect(Collectors.groupingBy(AuditEvent::getApplicationId));

        return index(applications, byApplication);
    }

    @SchemaMapping(typeName = "Application", field = "annualTurnoverUsd")
    public String annualTurnoverUsd(ClientApplication application) {
        return application.getAnnualTurnoverUsd().toPlainString();
    }

    @SchemaMapping(typeName = "Application", field = "expectedMonthlyVolumeUsd")
    public String expectedMonthlyVolumeUsd(ClientApplication application) {
        return application.getExpectedMonthlyVolumeUsd().toPlainString();
    }

    @SchemaMapping(typeName = "Application", field = "createdAt")
    public String createdAt(ClientApplication application) {
        return application.getCreatedAt().toString();
    }

    @SchemaMapping(typeName = "Application", field = "updatedAt")
    public String updatedAt(ClientApplication application) {
        return application.getUpdatedAt().toString();
    }

    @SchemaMapping(typeName = "BeneficialOwner", field = "dateOfBirth")
    public String dateOfBirth(UltimateBeneficialOwner owner) {
        return owner.getDateOfBirth().toString();
    }

    @SchemaMapping(typeName = "BeneficialOwner", field = "ownershipPercentage")
    public String ownershipPercentage(UltimateBeneficialOwner owner) {
        return owner.getOwnershipPercentage().toPlainString();
    }

    @SchemaMapping(typeName = "AuditEvent", field = "occurredAt")
    public String occurredAt(AuditEvent event) {
        return Instant.from(event.getOccurredAt()).toString();
    }

    private Collection<UUID> idsOf(List<ClientApplication> applications) {
        return applications.stream().map(ClientApplication::getId).toList();
    }

    /**
     * Batch mappings must return an entry for every key, including the ones with nothing
     * to show; a missing key would resolve to null against a non-null list field.
     */
    private <T> Map<ClientApplication, List<T>> index(List<ClientApplication> applications,
                                                      Map<UUID, List<T>> byApplicationId) {
        return applications.stream().collect(Collectors.toMap(
                Function.identity(),
                application -> byApplicationId.getOrDefault(application.getId(), List.of()),
                (left, right) -> left,
                java.util.LinkedHashMap::new));
    }

    /** Page envelope matching the ApplicationPage type in the schema. */
    public record ApplicationPage(
            List<ClientApplication> content,
            int page,
            int size,
            long totalElements,
            int totalPages) {
    }
}
