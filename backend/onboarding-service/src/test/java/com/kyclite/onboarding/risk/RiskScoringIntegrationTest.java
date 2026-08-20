package com.kyclite.onboarding.risk;

import static org.assertj.core.api.Assertions.assertThat;

import com.kyclite.onboarding.ApplicationFixtures;
import com.kyclite.onboarding.domain.ClientApplication;
import com.kyclite.onboarding.domain.EntityType;
import com.kyclite.onboarding.domain.RiskRating;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * The Customer Risk Assessment against the real seeded reference data.
 *
 * <p>The band boundaries are tested at 33/34 and 66/67 rather than at comfortable
 * mid-band values: an off-by-one in the banding is the defect that would quietly
 * misclassify the clients closest to a threshold, which are precisely the ones a
 * reviewer would be asked about.
 */
@SpringBootTest
@ActiveProfiles("test")
class RiskScoringIntegrationTest {

    @Autowired
    private JavaRiskScoringService engine;

    @Test
    @DisplayName("a clean UK software company scores in the LOW band")
    void scoresACleanCaseLow() {
        RiskAssessment assessment = engine.explain(ApplicationFixtures.lowRiskApplication());

        // GB 1 -> 6, PRIVATE_LIMITED 2 -> 6, SOFTWARE 2 -> 8, one layer with a
        // controlling owner -> 2, no PEP -> 0, under USD 100k -> 2.
        assertThat(assessment.score()).isEqualTo(24);
        assertThat(assessment.rating()).isEqualTo(RiskRating.LOW);
        assertThat(assessment.factors()).hasSize(6);
        assertThat(assessment.factors()).extracting(RiskFactor::weight).containsExactly(30, 15, 20, 15, 10, 10);
    }

    @Test
    @DisplayName("the weights sum to exactly 100, so the score really is a percentage")
    void weightsSumToOneHundred() {
        RiskAssessment assessment = engine.explain(ApplicationFixtures.lowRiskApplication());

        assertThat(assessment.factors().stream().mapToInt(RiskFactor::weight).sum()).isEqualTo(100);
    }

    @Test
    @DisplayName("33 is the last LOW score")
    void scoreOfThirtyThreeIsLow() {
        ClientApplication application = boundaryCase(
                "ES", "ES", EntityType.PUBLIC_LISTED, "SOFTWARE", 1, false,
                "2000000.00", List.of(ApplicationFixtures.owner("Ana Torres", "40.00", false)));

        RiskAssessment assessment = engine.explain(application);

        assertThat(assessment.score()).isEqualTo(33);
        assertThat(assessment.rating()).isEqualTo(RiskRating.LOW);
    }

    @Test
    @DisplayName("34 is the first MEDIUM score")
    void scoreOfThirtyFourIsMedium() {
        ClientApplication application = boundaryCase(
                "ES", "ES", EntityType.PRIVATE_LIMITED, "SOFTWARE", 1, false,
                "500000.00", List.of(ApplicationFixtures.owner("Ana Torres", "40.00", false)));

        RiskAssessment assessment = engine.explain(application);

        assertThat(assessment.score()).isEqualTo(34);
        assertThat(assessment.rating()).isEqualTo(RiskRating.MEDIUM);
    }

    @Test
    @DisplayName("66 is the last MEDIUM score")
    void scoreOfSixtySixIsMedium() {
        ClientApplication application = boundaryCase(
                "IN", "IN", EntityType.PRIVATE_LIMITED, "REAL_ESTATE", 3, true,
                "12000000.00", List.of(ApplicationFixtures.owner("Rohit Menon", "51.00", false)));

        RiskAssessment assessment = engine.explain(application);

        assertThat(assessment.score()).isEqualTo(66);
        assertThat(assessment.rating()).isEqualTo(RiskRating.MEDIUM);
    }

    @Test
    @DisplayName("67 is the first HIGH score")
    void scoreOfSixtySevenIsHigh() {
        ClientApplication application = boundaryCase(
                "RU", "RU", EntityType.PRIVATE_LIMITED, "CONSTRUCTION", 2, true,
                "500000.00", List.of(
                        ApplicationFixtures.owner("Irina Sokolova", "20.00", false),
                        ApplicationFixtures.owner("Pavel Orlov", "15.00", false)));

        RiskAssessment assessment = engine.explain(application);

        assertThat(assessment.score()).isEqualTo(67);
        assertThat(assessment.rating()).isEqualTo(RiskRating.HIGH);
    }

    @Test
    @DisplayName("the worse of the two jurisdictions drives the country factor")
    void takesTheWorseOfTheTwoJurisdictions() {
        ClientApplication cleanIncorporation = boundaryCase(
                "GB", "IR", EntityType.PRIVATE_LIMITED, "SOFTWARE", 1, false,
                "40000.00", List.of(ApplicationFixtures.owner("Jane Fletcher", "60.00", false)));

        RiskFactor country = factor(engine.explain(cleanIncorporation), RiskFactor.COUNTRY);

        assertThat(country.points()).isEqualTo(30);
        assertThat(country.rationale()).contains("5 of 5").contains("IR");
    }

    @Test
    @DisplayName("a structure with no 25 per cent owner takes the opacity surcharge")
    void addsTheOpacitySurchargeWhenNoOwnerControls() {
        ClientApplication withController = boundaryCase(
                "GB", "GB", EntityType.PRIVATE_LIMITED, "SOFTWARE", 1, false,
                "40000.00", List.of(ApplicationFixtures.owner("Jane Fletcher", "60.00", false)));
        ClientApplication withoutController = boundaryCase(
                "GB", "GB", EntityType.PRIVATE_LIMITED, "SOFTWARE", 1, false,
                "40000.00", List.of(
                        ApplicationFixtures.owner("Jane Fletcher", "20.00", false),
                        ApplicationFixtures.owner("Tom Reid", "15.00", false)));

        int with = factor(engine.explain(withController), RiskFactor.OWNERSHIP).points();
        int without = factor(engine.explain(withoutController), RiskFactor.OWNERSHIP).points();

        assertThat(without - with).isEqualTo(5);
        assertThat(factor(engine.explain(withoutController), RiskFactor.OWNERSHIP).rationale())
                .contains("no beneficial owner holding 25% or more");
    }

    @Test
    @DisplayName("a PEP beneficial owner exposes the applicant even when the applicant is not one")
    void treatsAPepOwnerAsPepExposure() {
        ClientApplication application = boundaryCase(
                "GB", "GB", EntityType.PRIVATE_LIMITED, "SOFTWARE", 1, false,
                "40000.00", List.of(ApplicationFixtures.owner("Jane Fletcher", "60.00", true)));

        assertThat(factor(engine.explain(application), RiskFactor.PEP).points()).isEqualTo(10);
    }

    @Test
    @DisplayName("ownership layers beyond five add nothing further")
    void capsOwnershipLayersAtFive() {
        ClientApplication fiveLayers = boundaryCase("GB", "GB", EntityType.PRIVATE_LIMITED, "SOFTWARE",
                5, false, "40000.00", List.of(ApplicationFixtures.owner("Jane Fletcher", "60.00", false)));
        ClientApplication twentyLayers = boundaryCase("GB", "GB", EntityType.PRIVATE_LIMITED, "SOFTWARE",
                20, false, "40000.00", List.of(ApplicationFixtures.owner("Jane Fletcher", "60.00", false)));

        assertThat(engine.explain(fiveLayers).score()).isEqualTo(engine.explain(twentyLayers).score());
    }

    @Test
    @DisplayName("each volume band scores its documented points")
    void bandsTheTransactionProfile() {
        assertThat(volumePoints("99999.99")).isEqualTo(2);
        assertThat(volumePoints("100000.00")).isEqualTo(6);
        assertThat(volumePoints("999999.99")).isEqualTo(6);
        assertThat(volumePoints("1000000.00")).isEqualTo(8);
        assertThat(volumePoints("9999999.99")).isEqualTo(8);
        assertThat(volumePoints("10000000.00")).isEqualTo(10);
    }

    @Test
    @DisplayName("an unmapped sector is treated as mid-risk, never as no risk")
    void treatsUnknownReferenceDataAsMidRisk() {
        ClientApplication application = boundaryCase(
                "GB", "GB", EntityType.PRIVATE_LIMITED, "NOT_A_REAL_SECTOR", 1, false,
                "40000.00", List.of(ApplicationFixtures.owner("Jane Fletcher", "60.00", false)));

        assertThat(factor(engine.explain(application), RiskFactor.INDUSTRY).points()).isEqualTo(12);
    }

    private int volumePoints(String volume) {
        ClientApplication application = boundaryCase("GB", "GB", EntityType.PRIVATE_LIMITED, "SOFTWARE",
                1, false, volume, List.of(ApplicationFixtures.owner("Jane Fletcher", "60.00", false)));
        return factor(engine.explain(application), RiskFactor.TRANSACTION_PROFILE).points();
    }

    private RiskFactor factor(RiskAssessment assessment, String code) {
        return assessment.factors().stream()
                .filter(candidate -> candidate.code().equals(code))
                .findFirst()
                .orElseThrow();
    }

    private ClientApplication boundaryCase(String incorporation,
                                           String operation,
                                           EntityType entityType,
                                           String industryCode,
                                           int layers,
                                           boolean pep,
                                           String monthlyVolume,
                                           List<com.kyclite.onboarding.domain.UltimateBeneficialOwner> owners) {
        ClientApplication application = ApplicationFixtures.lowRiskApplication();
        application.setCountryOfIncorporation(incorporation);
        application.setCountryOfOperation(operation);
        application.setEntityType(entityType);
        application.setIndustryCode(industryCode);
        application.setOwnershipLayers(layers);
        application.setPep(pep);
        application.setExpectedMonthlyVolumeUsd(new BigDecimal(monthlyVolume));
        application.replaceBeneficialOwners(new ArrayList<>(owners));
        return application;
    }
}
