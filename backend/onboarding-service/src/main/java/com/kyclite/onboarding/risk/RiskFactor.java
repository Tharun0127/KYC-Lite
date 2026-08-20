package com.kyclite.onboarding.risk;

/**
 * One weighted contribution to the Customer Risk Assessment.
 *
 * <p>The breakdown is part of the product, not debug output: a checker who cannot see
 * why a client scored 72 cannot defend the decision, and a regulator will ask.
 *
 * @param code stable identifier the UI keys off
 * @param label human-readable factor name
 * @param weight the factor's maximum contribution to the 100-point scale
 * @param points what this application actually scored on the factor
 * @param rationale one sentence explaining the points, shown in the detail view
 */
public record RiskFactor(String code, String label, int weight, int points, String rationale) {

    public static final String COUNTRY = "COUNTRY_RISK";
    public static final String ENTITY_STRUCTURE = "ENTITY_STRUCTURE";
    public static final String INDUSTRY = "INDUSTRY_RISK";
    public static final String OWNERSHIP = "OWNERSHIP_OPACITY";
    public static final String PEP = "PEP_EXPOSURE";
    public static final String TRANSACTION_PROFILE = "TRANSACTION_PROFILE";
}
