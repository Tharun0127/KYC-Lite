package com.kyclite.onboarding.domain;

import com.kyclite.common.constants.ApiConstants;

/** Customer Risk Assessment band. */
public enum RiskRating {
    LOW,
    MEDIUM,
    HIGH;

    /** Bands the 0-100 CRA score: 0-33 LOW, 34-66 MEDIUM, 67-100 HIGH. */
    public static RiskRating forScore(int score) {
        if (score <= ApiConstants.RISK_BAND_LOW_MAX) {
            return LOW;
        }
        return score <= ApiConstants.RISK_BAND_MEDIUM_MAX ? MEDIUM : HIGH;
    }
}
