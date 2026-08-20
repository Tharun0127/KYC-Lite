package com.kyclite.onboarding;

import com.kyclite.onboarding.domain.ApplicationStatus;
import com.kyclite.onboarding.domain.ClientApplication;
import com.kyclite.onboarding.domain.EntityType;
import com.kyclite.onboarding.domain.TaxResidency;
import com.kyclite.onboarding.domain.UltimateBeneficialOwner;
import com.kyclite.onboarding.dto.ApplicationRequests;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Builders for the onboarding tests.
 *
 * <p>Every default here is deliberately low-risk, so a test that cares about one factor
 * can vary that factor alone and know the rest contributed a known floor.
 */
public final class ApplicationFixtures {

    public static final String MAKER = "alice.maker";
    public static final String CHECKER = "bob.checker";

    private ApplicationFixtures() {
    }

    /** A clean, low-risk GB private limited company with one controlling owner. */
    public static ClientApplication lowRiskApplication() {
        ClientApplication application = ClientApplication.builder()
                .id(UUID.randomUUID())
                .legalName("Kestrel Software Studio Limited")
                .entityType(EntityType.PRIVATE_LIMITED)
                .countryOfIncorporation("GB")
                .countryOfOperation("GB")
                .industryCode("SOFTWARE")
                .annualTurnoverUsd(new BigDecimal("450000.00"))
                .expectedMonthlyVolumeUsd(new BigDecimal("40000.00"))
                .pep(false)
                .ownershipLayers(1)
                .status(ApplicationStatus.DRAFT)
                .makerId(MAKER)
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();
        application.replaceBeneficialOwners(new ArrayList<>(List.of(owner("Jane Marie Fletcher", "60.00", false))));
        application.replaceTaxResidencies(new ArrayList<>(List.of(taxResidency("GB", "GB1234567"))));
        return application;
    }

    public static UltimateBeneficialOwner owner(String fullName, String percentage, boolean pep) {
        return UltimateBeneficialOwner.builder()
                .id(UUID.randomUUID())
                .fullName(fullName)
                .dateOfBirth(LocalDate.of(1978, 4, 17))
                .nationality("GB")
                .ownershipPercentage(new BigDecimal(percentage))
                .pep(pep)
                .build();
    }

    public static TaxResidency taxResidency(String country, String tin) {
        return TaxResidency.builder()
                .id(UUID.randomUUID())
                .country(country)
                .tin(tin)
                .crsReportable(true)
                .fatcaReportable(false)
                .build();
    }

    /** The wire payload equivalent of {@link #lowRiskApplication()}. */
    public static ApplicationRequests.CreateApplication createRequest() {
        return new ApplicationRequests.CreateApplication(
                "Kestrel Software Studio Limited",
                EntityType.PRIVATE_LIMITED,
                "GB",
                "GB",
                "SOFTWARE",
                new BigDecimal("450000.00"),
                new BigDecimal("40000.00"),
                false,
                1,
                List.of(new ApplicationRequests.UboPayload(
                        "Jane Marie Fletcher", LocalDate.of(1978, 4, 17), "GB",
                        new BigDecimal("60.00"), false)),
                List.of(new ApplicationRequests.TaxResidencyPayload("GB", "GB1234567", true, false)));
    }

    /** A case whose legal name matches a pinned entry on the bundled sanctions list. */
    public static ApplicationRequests.CreateApplication sanctionedCreateRequest() {
        return new ApplicationRequests.CreateApplication(
                "Orion Maritime Logistics Ltd",
                EntityType.PRIVATE_LIMITED,
                "CY",
                "RU",
                "LOGISTICS",
                new BigDecimal("18000000.00"),
                new BigDecimal("2400000.00"),
                false,
                3,
                List.of(new ApplicationRequests.UboPayload(
                        "Dmitry Volkov", LocalDate.of(1969, 11, 2), "RU",
                        new BigDecimal("55.00"), false)),
                List.of(new ApplicationRequests.TaxResidencyPayload("CY", "CY9988776", true, false)));
    }

    public static ApplicationRequests.UpdateApplication updateRequestFrom(
            ApplicationRequests.CreateApplication source, long version) {
        return new ApplicationRequests.UpdateApplication(
                source.legalName(),
                source.entityType(),
                source.countryOfIncorporation(),
                source.countryOfOperation(),
                source.industryCode(),
                source.annualTurnoverUsd(),
                source.expectedMonthlyVolumeUsd(),
                source.pep(),
                source.ownershipLayers(),
                source.beneficialOwners(),
                source.taxResidencies(),
                version);
    }
}
