package com.kyclite.onboarding.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.kyclite.onboarding.domain.ApplicationStatus;
import com.kyclite.onboarding.domain.ClientApplication;
import com.kyclite.onboarding.domain.EntityType;
import com.kyclite.onboarding.domain.RiskRating;
import com.kyclite.onboarding.domain.UltimateBeneficialOwner;
import com.kyclite.onboarding.repository.ClientApplicationRepository;
import com.kyclite.onboarding.risk.JavaRiskScoringService;
import com.kyclite.onboarding.risk.PlSqlRiskScoringService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/**
 * Proves the two Customer Risk Assessment engines agree.
 *
 * <p>The CRA model is specified once and implemented twice, in Java and in PL/SQL. That is
 * only defensible if someone checks: a model documented in one language and executed in
 * another is exactly where a silent divergence hides, and it would not surface as a bug
 * report -- it would surface as a misrated client.
 *
 * <p>The twenty fixtures are chosen to span the model rather than to be realistic: every
 * entity type, both ends of the country and sector scales, PEP on the applicant and on an
 * owner, opaque and transparent ownership, and each transaction-volume band.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RiskParityOracleIT extends AbstractOracleIT {

    @Autowired
    private ClientApplicationRepository applications;

    @Autowired
    private JavaRiskScoringService javaEngine;

    @Autowired
    private PlSqlRiskScoringService plSqlEngine;

    @Test
    @Transactional
    @DisplayName("PKG_RISK_ASSESSMENT and the Java engine agree on all twenty fixtures")
    void enginesAgreeAcrossTheFixtures() {
        List<ClientApplication> fixtures = fixtures();
        applications.saveAllAndFlush(fixtures);

        List<String> divergences = new ArrayList<>();
        for (ClientApplication application : fixtures) {
            int java = javaEngine.calculateScore(application);
            int plsql = plSqlEngine.calculateScore(application);
            if (java != plsql) {
                divergences.add("%s: java=%d plsql=%d".formatted(application.getLegalName(), java, plsql));
            }
        }

        assertThat(divergences)
                .describedAs("CRA engines disagreed on %d of %d fixtures", divergences.size(), fixtures.size())
                .isEmpty();
    }

    @Test
    @Transactional
    @DisplayName("the database engine bands its own scores the same way Java does")
    void ratingBandsAgree() {
        List<ClientApplication> fixtures = fixtures();
        applications.saveAllAndFlush(fixtures);

        for (ClientApplication application : fixtures) {
            int plsql = plSqlEngine.calculateScore(application);
            assertThat(RiskRating.forScore(plsql))
                    .describedAs("band for %s scoring %d", application.getLegalName(), plsql)
                    .isEqualTo(javaEngine.explain(application).rating());
        }
    }

    @Test
    @Transactional
    @DisplayName("every fixture scores inside the 0-100 scale")
    void scoresStayInRange() {
        List<ClientApplication> fixtures = fixtures();
        applications.saveAllAndFlush(fixtures);

        for (ClientApplication application : fixtures) {
            assertThat(plSqlEngine.calculateScore(application)).isBetween(0, 100);
        }
    }

    @Test
    @Transactional
    @DisplayName("the package raises ORA-20020 for an application that does not exist")
    void raisesForAnUnknownApplication() {
        ClientApplication ghost = ClientApplication.builder()
                .id(UUID.randomUUID())
                .legalName("Never Persisted Limited")
                .entityType(EntityType.PRIVATE_LIMITED)
                .countryOfIncorporation("GB")
                .countryOfOperation("GB")
                .industryCode("SOFTWARE")
                .annualTurnoverUsd(BigDecimal.ONE)
                .expectedMonthlyVolumeUsd(BigDecimal.ONE)
                .status(ApplicationStatus.DRAFT)
                .makerId("nobody")
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();

        assertThat(org.assertj.core.api.Assertions.catchThrowable(
                () -> plSqlEngine.calculateScore(ghost)))
                .isNotNull()
                .hasStackTraceContaining("20020");
    }

    /** Twenty applications spanning every dimension of the model. */
    private List<ClientApplication> fixtures() {
        List<ClientApplication> fixtures = new ArrayList<>(20);

        // 1-6: every entity type, otherwise identical, isolating the structure factor.
        for (EntityType type : EntityType.values()) {
            fixtures.add(application("Structure " + type, type, "GB", "GB", "SOFTWARE",
                    1, false, "40000", owners(owner("Structure Owner", "60", false))));
        }

        // 7-10: the country scale, from a FATF member to a call-for-action jurisdiction.
        fixtures.add(application("Jurisdiction Low", EntityType.PRIVATE_LIMITED, "GB", "GB",
                "SOFTWARE", 1, false, "40000", owners(owner("Low Owner", "60", false))));
        fixtures.add(application("Jurisdiction Medium", EntityType.PRIVATE_LIMITED, "IN", "MX",
                "SOFTWARE", 1, false, "40000", owners(owner("Medium Owner", "60", false))));
        fixtures.add(application("Jurisdiction High", EntityType.PRIVATE_LIMITED, "RU", "GB",
                "SOFTWARE", 1, false, "40000", owners(owner("High Owner", "60", false))));
        fixtures.add(application("Jurisdiction Listed", EntityType.PRIVATE_LIMITED, "GB", "IR",
                "SOFTWARE", 1, false, "40000", owners(owner("Listed Owner", "60", false))));

        // 11-13: the sector scale.
        fixtures.add(application("Sector Low", EntityType.PRIVATE_LIMITED, "GB", "GB",
                "AGRICULTURE", 1, false, "40000", owners(owner("Sector Owner", "60", false))));
        fixtures.add(application("Sector Medium", EntityType.PRIVATE_LIMITED, "GB", "GB",
                "CONSTRUCTION", 1, false, "40000", owners(owner("Sector Owner", "60", false))));
        fixtures.add(application("Sector High", EntityType.PRIVATE_LIMITED, "GB", "GB",
                "CRYPTO_VASP", 1, false, "40000", owners(owner("Sector Owner", "60", false))));

        // 14-16: ownership opacity, including a structure with no controlling owner and
        // one with no owners recorded at all.
        fixtures.add(application("Opaque Layers", EntityType.PRIVATE_LIMITED, "GB", "GB",
                "SOFTWARE", 5, false, "40000", owners(owner("Deep Owner", "80", false))));
        fixtures.add(application("No Controller", EntityType.PRIVATE_LIMITED, "GB", "GB",
                "SOFTWARE", 2, false, "40000",
                owners(owner("Minor A", "20", false), owner("Minor B", "15", false))));
        fixtures.add(application("No Owners Recorded", EntityType.PRIVATE_LIMITED, "GB", "GB",
                "SOFTWARE", 1, false, "40000", owners()));

        // 17-18: PEP exposure at the applicant and at a beneficial owner.
        fixtures.add(application("Applicant PEP", EntityType.PRIVATE_LIMITED, "GB", "GB",
                "SOFTWARE", 1, true, "40000", owners(owner("Clean Owner", "60", false))));
        fixtures.add(application("Owner PEP", EntityType.PRIVATE_LIMITED, "GB", "GB",
                "SOFTWARE", 1, false, "40000", owners(owner("Exposed Owner", "60", true))));

        // 19-20: the top and bottom transaction bands, plus a worst case across the board.
        fixtures.add(application("Volume Top Band", EntityType.PRIVATE_LIMITED, "GB", "GB",
                "SOFTWARE", 1, false, "25000000", owners(owner("Volume Owner", "60", false))));
        fixtures.add(application("Worst Case", EntityType.TRUST, "IR", "KP",
                "CRYPTO_VASP", 9, true, "50000000",
                owners(owner("Opaque One", "10", true), owner("Opaque Two", "10", false))));

        return fixtures;
    }

    private ClientApplication application(String legalName,
                                          EntityType entityType,
                                          String incorporation,
                                          String operation,
                                          String industryCode,
                                          int layers,
                                          boolean pep,
                                          String monthlyVolume,
                                          List<UltimateBeneficialOwner> owners) {
        ClientApplication application = ClientApplication.builder()
                .id(UUID.randomUUID())
                .legalName(legalName)
                .entityType(entityType)
                .countryOfIncorporation(incorporation)
                .countryOfOperation(operation)
                .industryCode(industryCode)
                .annualTurnoverUsd(new BigDecimal(monthlyVolume).multiply(BigDecimal.valueOf(12)))
                .expectedMonthlyVolumeUsd(new BigDecimal(monthlyVolume))
                .pep(pep)
                .ownershipLayers(layers)
                .status(ApplicationStatus.DRAFT)
                .makerId("parity.fixture")
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();
        application.replaceBeneficialOwners(new ArrayList<>(owners));
        return application;
    }

    private List<UltimateBeneficialOwner> owners(UltimateBeneficialOwner... owners) {
        return List.of(owners);
    }

    private UltimateBeneficialOwner owner(String fullName, String percentage, boolean pep) {
        return UltimateBeneficialOwner.builder()
                .id(UUID.randomUUID())
                .fullName(fullName)
                .dateOfBirth(LocalDate.of(1980, 6, 1))
                .nationality("GB")
                .ownershipPercentage(new BigDecimal(percentage))
                .pep(pep)
                .build();
    }
}
