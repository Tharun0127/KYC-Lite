package com.kyclite.onboarding.risk;

import com.kyclite.onboarding.domain.RiskRating;
import java.util.List;

/**
 * A scored Customer Risk Assessment: the total, its band, and the factors that produced it.
 *
 * @param score 0-100 CRA score
 * @param rating the band the score falls in, before any sanctions override
 * @param factors the six weighted contributions, in presentation order
 */
public record RiskAssessment(int score, RiskRating rating, List<RiskFactor> factors) {

    public static RiskAssessment of(List<RiskFactor> factors) {
        int total = factors.stream().mapToInt(RiskFactor::points).sum();
        int clamped = Math.clamp(total, 0, 100);
        return new RiskAssessment(clamped, RiskRating.forScore(clamped), List.copyOf(factors));
    }

    /**
     * The same breakdown re-banded around an authoritative score from another engine.
     * Used when the database is the system of record for the total.
     */
    public RiskAssessment withScore(int authoritativeScore) {
        int clamped = Math.clamp(authoritativeScore, 0, 100);
        return new RiskAssessment(clamped, RiskRating.forScore(clamped), factors);
    }
}
