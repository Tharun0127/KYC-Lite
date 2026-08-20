package com.kyclite.onboarding.risk;

import com.kyclite.onboarding.domain.ClientApplication;

/**
 * A Customer Risk Assessment engine.
 *
 * <p>Two implementations exist deliberately: the model is specified once and built twice,
 * in Java and in PL/SQL, and a parity test asserts they agree. That is what lets the
 * database engine be the system of record without taking its arithmetic on trust.
 */
public interface RiskScoringService {

    /** @return the 0-100 CRA score for this application */
    int calculateScore(ClientApplication application);

    /** Identifies the engine in logs and in the discrepancy warning. */
    String engineName();
}
