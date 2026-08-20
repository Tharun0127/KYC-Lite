package com.kyclite.onboarding.risk;

import com.kyclite.onboarding.domain.ClientApplication;
import com.kyclite.onboarding.repository.CountryRiskRepository;
import com.kyclite.onboarding.repository.IndustryRiskRepository;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Customer Risk Assessment model in Java.
 *
 * <p>Mirrors PKG_RISK_ASSESSMENT exactly, and additionally produces the factor-by-factor
 * breakdown the PL/SQL function cannot return. Every weight divides evenly into its
 * 1-5 input scale, so both engines work in whole points and can never drift on rounding
 * -- that is a deliberate property of the weighting, not a coincidence.
 *
 * <pre>
 * Country risk        30   max(incorporation, operation) / 5 * 30   = raw * 6
 * Entity structure    15   structure score / 5 * 15                 = raw * 3
 * Industry risk       20   sector score / 5 * 20                    = raw * 4
 * Ownership opacity   15   min(layers, 5) / 5 * 10, plus 5 flat     = min * 2 (+5)
 * PEP exposure        10   all or nothing
 * Transaction profile 10   banded on expected monthly volume
 * </pre>
 */
@Service
public class JavaRiskScoringService implements RiskScoringService {

    private static final int MAX_FACTOR_SCORE = 5;
    private static final int MAX_LAYERS = 5;

    private static final int WEIGHT_COUNTRY = 30;
    private static final int WEIGHT_ENTITY = 15;
    private static final int WEIGHT_INDUSTRY = 20;
    private static final int WEIGHT_OWNERSHIP = 15;
    private static final int WEIGHT_LAYERS = 10;
    private static final int OPAQUE_OWNER_FLAT = 5;
    private static final int WEIGHT_PEP = 10;
    private static final int WEIGHT_TRANSACTION = 10;

    /** An unmapped country or sector is mid-risk: unknown must never be cheaper than known. */
    private static final int DEFAULT_REFERENCE_SCORE = 3;

    private static final BigDecimal BAND_100K = new BigDecimal("100000");
    private static final BigDecimal BAND_1M = new BigDecimal("1000000");
    private static final BigDecimal BAND_10M = new BigDecimal("10000000");

    private final CountryRiskRepository countries;
    private final IndustryRiskRepository industries;

    public JavaRiskScoringService(CountryRiskRepository countries, IndustryRiskRepository industries) {
        this.countries = countries;
        this.industries = industries;
    }

    @Override
    @Transactional(readOnly = true)
    public int calculateScore(ClientApplication application) {
        return explain(application).score();
    }

    @Override
    public String engineName() {
        return "java";
    }

    /** The full assessment, including the breakdown shown to the checker. */
    @Transactional(readOnly = true)
    public RiskAssessment explain(ClientApplication application) {
        return RiskAssessment.of(List.of(
                countryFactor(application),
                entityStructureFactor(application),
                industryFactor(application),
                ownershipFactor(application),
                pepFactor(application),
                transactionProfileFactor(application)));
    }

    /** The worse of the two jurisdictions drives the score; a clean one does not dilute it. */
    private RiskFactor countryFactor(ClientApplication application) {
        int incorporation = countryScore(application.getCountryOfIncorporation());
        int operation = countryScore(application.getCountryOfOperation());
        int worst = Math.max(incorporation, operation);
        String worstCode = incorporation >= operation
                ? application.getCountryOfIncorporation()
                : application.getCountryOfOperation();

        return new RiskFactor(RiskFactor.COUNTRY, "Country risk", WEIGHT_COUNTRY,
                worst * (WEIGHT_COUNTRY / MAX_FACTOR_SCORE),
                "Highest jurisdiction score is %d of 5, driven by %s".formatted(worst, worstCode));
    }

    private RiskFactor entityStructureFactor(ClientApplication application) {
        int raw = application.getEntityType().structureScore();
        return new RiskFactor(RiskFactor.ENTITY_STRUCTURE, "Entity structure", WEIGHT_ENTITY,
                raw * (WEIGHT_ENTITY / MAX_FACTOR_SCORE),
                "%s carries a structural opacity score of %d of 5"
                        .formatted(application.getEntityType(), raw));
    }

    private RiskFactor industryFactor(ClientApplication application) {
        int raw = industryScore(application.getIndustryCode());
        return new RiskFactor(RiskFactor.INDUSTRY, "Industry risk", WEIGHT_INDUSTRY,
                raw * (WEIGHT_INDUSTRY / MAX_FACTOR_SCORE),
                "Sector %s scores %d of 5".formatted(application.getIndustryCode(), raw));
    }

    private RiskFactor ownershipFactor(ClientApplication application) {
        int layers = Math.min(application.getOwnershipLayers(), MAX_LAYERS);
        int layerPoints = layers * (WEIGHT_LAYERS / MAX_LAYERS);
        boolean opaque = !application.hasIdentifiedController();
        int points = layerPoints + (opaque ? OPAQUE_OWNER_FLAT : 0);

        String rationale = opaque
                ? "%d ownership layer(s) and no beneficial owner holding 25%% or more".formatted(layers)
                : "%d ownership layer(s) with an identified controlling owner".formatted(layers);

        return new RiskFactor(RiskFactor.OWNERSHIP, "Ownership opacity", WEIGHT_OWNERSHIP, points, rationale);
    }

    private RiskFactor pepFactor(ClientApplication application) {
        boolean exposed = application.hasPepExposure();
        return new RiskFactor(RiskFactor.PEP, "PEP exposure", WEIGHT_PEP,
                exposed ? WEIGHT_PEP : 0,
                exposed
                        ? "The applicant or a beneficial owner is politically exposed"
                        : "No politically exposed person identified");
    }

    private RiskFactor transactionProfileFactor(ClientApplication application) {
        BigDecimal volume = application.getExpectedMonthlyVolumeUsd();
        int points;
        String band;
        if (volume.compareTo(BAND_100K) < 0) {
            points = 2;
            band = "under USD 100k";
        } else if (volume.compareTo(BAND_1M) < 0) {
            points = 6;
            band = "USD 100k to 1m";
        } else if (volume.compareTo(BAND_10M) < 0) {
            points = 8;
            band = "USD 1m to 10m";
        } else {
            points = 10;
            band = "USD 10m and above";
        }
        return new RiskFactor(RiskFactor.TRANSACTION_PROFILE, "Transaction profile", WEIGHT_TRANSACTION,
                points, "Expected monthly volume falls in the %s band".formatted(band));
    }

    private int countryScore(String code) {
        return countries.findById(code)
                .map(com.kyclite.onboarding.domain.CountryRisk::getRiskScore)
                .orElse(DEFAULT_REFERENCE_SCORE);
    }

    private int industryScore(String code) {
        return industries.findById(code)
                .map(com.kyclite.onboarding.domain.IndustryRisk::getRiskScore)
                .orElse(DEFAULT_REFERENCE_SCORE);
    }
}
