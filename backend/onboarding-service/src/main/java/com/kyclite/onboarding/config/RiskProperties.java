package com.kyclite.onboarding.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Which Customer Risk Assessment engine is the system of record.
 *
 * @param engine PLSQL against Oracle, JAVA where no database package is available
 */
@ConfigurationProperties(prefix = "kyc.risk")
public record RiskProperties(Engine engine) {

    public RiskProperties {
        engine = engine == null ? Engine.PLSQL : engine;
    }

    public enum Engine {
        /** Calls PKG_RISK_ASSESSMENT; the deployed default. */
        PLSQL,
        /** Pure Java; used by the H2-backed fast test suite. */
        JAVA
    }
}
