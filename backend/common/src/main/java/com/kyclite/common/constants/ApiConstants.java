package com.kyclite.common.constants;

/** Values that must stay identical on both sides of the service boundary. */
public final class ApiConstants {

    public static final String API_V1 = "/api/v1";

    /** Header carrying the caller identity on internal service-to-service hops. */
    public static final String HEADER_ACTOR_ID = "X-Actor-Id";
    public static final String HEADER_ACTOR_ROLE = "X-Actor-Role";

    /** Below this score a candidate is not worth surfacing to an analyst. */
    public static final int SCORE_DISCARD_BELOW = 85;
    /** At or above this score the match is treated as confirmed rather than potential. */
    public static final int SCORE_CONFIRMED_AT = 95;

    public static final int RISK_BAND_LOW_MAX = 33;
    public static final int RISK_BAND_MEDIUM_MAX = 66;

    private ApiConstants() {
    }
}
